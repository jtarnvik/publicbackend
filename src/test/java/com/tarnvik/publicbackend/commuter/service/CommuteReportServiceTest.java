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
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.model.domain.repository.SavedCommuteReportRepository;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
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
  private final CommuteReportService service =
    new CommuteReportService(commuteService, pushoverProvider, repository, Duration.ofMillis(1));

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
}
