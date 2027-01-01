package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeDay;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.model.domain.repository.SavedCommuteReportRepository;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CommuteReportServiceTest {
  private static final Instant NOW = Instant.parse("2026-09-01T06:00:00Z");
  private static final CommuteReport GREEN = report(CommuteVerdict.GREEN, CommuteVerdict.GREEN);
  private static final CommuteReport TRAIN_UNKNOWN = report(CommuteVerdict.GREEN, CommuteVerdict.UNKNOWN);

  private final CommuteService commuteService = mock(CommuteService.class);
  private final PushoverProvider pushoverProvider = mock(PushoverProvider.class);
  private final SavedCommuteReportRepository repository = mock(SavedCommuteReportRepository.class);
  private final OfficeDayService officeDayService = mock(OfficeDayService.class);
  private final CommuteReportService service =
    new CommuteReportService(commuteService, pushoverProvider, repository, officeDayService, Duration.ofMillis(1));

  private static CommuteReport report(CommuteVerdict bus, CommuteVerdict train) {
    return CommuteReport.builder().leg(CommuteLeg.MORNING).createdAt(NOW).bus(part(bus)).train(part(train))
      .metro(new CommuteMetro(1, 0, null)).verdict(CommuteVerdict.worst(bus, train)).cancellationsKnown(true).build();
  }

  private static CommuteAssessment part(CommuteVerdict verdict) {
    return CommuteAssessment.builder().verdict(verdict).reasons(List.of("a"))
      .travelWindow(new CommuteWindow(NOW, NOW.plusSeconds(1800))).build();
  }

  private SavedCommuteReport saved() {
    ArgumentCaptor<SavedCommuteReport> captor = ArgumentCaptor.forClass(SavedCommuteReport.class);
    verify(repository).save(captor.capture());
    return captor.getValue();
  }

  private CommuteMessage pushed() {
    ArgumentCaptor<CommuteMessage> captor = ArgumentCaptor.forClass(CommuteMessage.class);
    verify(pushoverProvider).sendCommuteReport(captor.capture());
    return captor.getValue();
  }

  @BeforeEach
  void pushoverWorks() {
    when(pushoverProvider.sendCommuteReport(any())).thenReturn(true);
  }

  @Test
  void aReportIsSentAndThenSaved() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    CommuteDelivery delivery = service.send(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    assertThat(delivery).isEqualTo(new CommuteDelivery(pushed(), true));
    InOrder order = inOrder(pushoverProvider, repository);
    order.verify(pushoverProvider).sendCommuteReport(any());
    order.verify(repository).save(any());
    verify(commuteService).createReport(CommuteLeg.MORNING);
    assertThat(pushed().title()).isEqualTo("🟢 Till jobbet: ser bra ut");
    assertThat(saved().getMessage()).startsWith("🟢 Till jobbet: ser bra ut\nBuss");
    assertThat(saved().getKind()).isEqualTo(CommuteReportKind.SCHEDULED);
    assertThat(saved().isSent()).isTrue();
  }

  @Test
  void anUnknownPartIsTriedAgain() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(TRAIN_UNKNOWN, GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    verify(commuteService, times(2)).createReport(CommuteLeg.MORNING);
    assertThat(pushed().title()).contains("ser bra ut");
    assertThat(saved().getVerdict()).isEqualTo(CommuteVerdict.GREEN);
  }

  @Test
  void anUnknownPartIsTriedAgainEvenWhenTheOtherPartIsRed() {
    when(commuteService.createReport(CommuteLeg.MORNING))
      .thenReturn(report(CommuteVerdict.RED, CommuteVerdict.UNKNOWN), report(CommuteVerdict.RED, CommuteVerdict.GREEN));

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(saved().getTrainVerdict()).isEqualTo(CommuteVerdict.GREEN);
  }

  @Test
  void aLastingUnknownIsSentAfterTwoRetries() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(TRAIN_UNKNOWN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    verify(commuteService, times(3)).createReport(CommuteLeg.MORNING);
    assertThat(pushed().title()).contains("går inte att bedöma");
  }

  @Test
  void aManualReportIsNotTriedAgain() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(TRAIN_UNKNOWN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.MANUAL);

    verify(commuteService).createReport(CommuteLeg.MORNING);
    assertThat(saved().getKind()).isEqualTo(CommuteReportKind.MANUAL);
  }

  @Test
  void aReportThatCannotBeMadeIsSaidSo() {
    when(commuteService.createReport(CommuteLeg.AFTERNOON)).thenThrow(new IllegalStateException("secret details"));

    service.send(CommuteLeg.AFTERNOON, CommuteReportKind.SCHEDULED);

    assertThat(pushed()).isEqualTo(new CommuteMessage("⚠️ Hem: ingen rapport", "Rapporten kunde inte skapas."));
    verifyNoInteractions(repository);
  }

  @Test
  void aReportPushoverRefusedIsSavedAsNotSent() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);
    when(pushoverProvider.sendCommuteReport(any())).thenReturn(false);

    CommuteDelivery delivery = service.send(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    assertThat(delivery.sent()).isFalse();
    assertThat(saved().isSent()).isFalse();
  }

  @Test
  void aFailureToSaveDoesNotSendASecondPush() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);
    when(repository.save(any())).thenThrow(new IllegalStateException("no database"));

    assertThatCode(() -> service.send(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED)).doesNotThrowAnyException();

    verify(pushoverProvider).sendCommuteReport(any());
  }

  private void sentEarlierToday(CommuteVerdict bus, CommuteVerdict train) {
    SavedCommuteReport earlier = new SavedCommuteReport();
    earlier.setVerdict(CommuteVerdict.worst(bus, train));
    earlier.setBusVerdict(bus);
    earlier.setTrainVerdict(train);
    when(repository.findFirstByLegAndSentTrueAndKindNotAndCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
      eq(CommuteLeg.MORNING), eq(CommuteReportKind.MANUAL), any())).thenReturn(Optional.of(earlier));
  }

  @Test
  void anUnchangedRecheckIsSavedButNotSent() {
    sentEarlierToday(CommuteVerdict.GREEN, CommuteVerdict.GREEN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    CommuteDelivery delivery = service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    verifyNoInteractions(pushoverProvider);
    assertThat(delivery.sent()).isFalse();
    assertThat(saved().isSent()).isFalse();
    assertThat(saved().getKind()).isEqualTo(CommuteReportKind.RECHECK);
    assertThat(saved().getMessage()).startsWith("🟢 Till jobbet: ser bra ut");
  }

  @Test
  void aRecheckThatIsWorseIsSentAsChanged() {
    sentEarlierToday(CommuteVerdict.GREEN, CommuteVerdict.GREEN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(report(CommuteVerdict.RED, CommuteVerdict.GREEN));

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("🔴 Ändrat! Till jobbet: stora problem");
    assertThat(saved().isSent()).isTrue();
  }

  @Test
  void aProblemThatHasMovedFromTheBusToTheTrainIsSentAsChanged() {
    sentEarlierToday(CommuteVerdict.RED, CommuteVerdict.GREEN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(report(CommuteVerdict.GREEN, CommuteVerdict.RED));

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("🔴 Ändrat! Till jobbet: stora problem");
  }

  @Test
  void aRecheckThatIsBetterIsSentAsChanged() {
    sentEarlierToday(CommuteVerdict.RED, CommuteVerdict.GREEN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("🟢 Ändrat! Till jobbet: ser bra ut");
  }

  @Test
  void aRecheckIsSentAsAnOrdinaryReportWhenNothingWasSentToday() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("🟢 Till jobbet: ser bra ut");
  }

  @Test
  void onlyReportsFromTodayInStockholmAreComparedWith() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    ArgumentCaptor<LocalDateTime> earliest = ArgumentCaptor.forClass(LocalDateTime.class);
    verify(repository).findFirstByLegAndSentTrueAndKindNotAndCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
      eq(CommuteLeg.MORNING), eq(CommuteReportKind.MANUAL), earliest.capture());
    ZoneId stockholm = ZoneId.of("Europe/Stockholm");
    assertThat(earliest.getValue().atZone(ZoneId.systemDefault()).toInstant())
      .isEqualTo(LocalDate.now(stockholm).atStartOfDay(stockholm).toInstant());
  }

  @Test
  void aRecheckThatCannotBeMadeIsSaidSo() {
    sentEarlierToday(CommuteVerdict.GREEN, CommuteVerdict.GREEN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenThrow(new IllegalStateException("secret details"));

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("⚠️ Till jobbet: ingen rapport");
  }

  @Test
  void aRecheckIsSentWhenTheEarlierReportCannotBeLookedUp() {
    when(repository.findFirstByLegAndSentTrueAndKindNotAndCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
      any(), any(), any())).thenThrow(new IllegalStateException("no database"));
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("🟢 Till jobbet: ser bra ut");
  }

  @Test
  void anOfficeDayGetsAnOrdinaryReport() {
    when(officeDayService.check(LocalDate.now(ZoneId.of("Europe/Stockholm")))).thenReturn(OfficeDay.YES);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    assertThat(pushed().text()).doesNotContain("Kalendern");
    assertThat(saved().isSent()).isTrue();
  }

  @Test
  void nothingIsMadeSentOrSavedOnOtherDays() {
    when(officeDayService.check(any())).thenReturn(OfficeDay.NO);

    service.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    verifyNoInteractions(commuteService, pushoverProvider, repository);
  }

  @Test
  void anUnreadableCalendarStillGivesAReportThatSaysSo() {
    when(officeDayService.check(any())).thenReturn(OfficeDay.UNKNOWN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    assertThat(pushed().title()).isEqualTo("🟢 Till jobbet: ser bra ut");
    assertThat(pushed().text()).endsWith("\nKalendern gick inte att läsa, så rapporten skickas för säkerhets skull.");
    assertThat(saved().getMessage()).contains("Kalendern gick inte att läsa");
  }

  @Test
  void anUnexpectedErrorInTheCalendarDoesNotStopTheReport() {
    when(officeDayService.check(any())).thenThrow(new IllegalStateException("secret details"));
    when(commuteService.createReport(CommuteLeg.MORNING)).thenThrow(new IllegalStateException("secret details"));

    service.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    assertThat(pushed()).isEqualTo(new CommuteMessage("⚠️ Till jobbet: ingen rapport",
      "Rapporten kunde inte skapas.\nKalendern gick inte att läsa, så rapporten skickas för säkerhets skull."));
  }

  /** At the first report the day was not in the calendar, so nothing was sent for the recheck to agree with. */
  @Test
  void aDayAddedAfterTheMorningReportGetsItsReportAtTheRecheck() {
    when(officeDayService.check(any())).thenReturn(OfficeDay.NO, OfficeDay.YES);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);
    service.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.RECHECK);

    assertThat(pushed().title()).isEqualTo("🟢 Till jobbet: ser bra ut");
    assertThat(saved().getKind()).isEqualTo(CommuteReportKind.RECHECK);
  }

  @Test
  void aReportAskedForByHandIgnoresTheCalendar() {
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.MANUAL);

    verifyNoInteractions(officeDayService);
    assertThat(saved().isSent()).isTrue();
  }

  @Test
  void anOrdinaryReportIsSentEvenWhenNothingHasChanged() {
    sentEarlierToday(CommuteVerdict.GREEN, CommuteVerdict.GREEN);
    when(commuteService.createReport(CommuteLeg.MORNING)).thenReturn(GREEN);

    service.send(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);

    assertThat(pushed().title()).isEqualTo("🟢 Till jobbet: ser bra ut");
  }
}
