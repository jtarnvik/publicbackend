package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeWeek;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OfficeWeekServiceTest {
  private final OfficeDayService officeDayService = mock(OfficeDayService.class);
  private final PushoverProvider pushoverProvider = mock(PushoverProvider.class);
  private final OfficeWeekService service = new OfficeWeekService(officeDayService, pushoverProvider);

  @BeforeEach
  void pushoverWorks() {
    when(pushoverProvider.sendOfficeWeek(any())).thenReturn(true);
  }

  @Test
  void theWeekThatStartsOnTheNextMondayIsSent() {
    when(officeDayService.checkWeek(any())).thenAnswer(call -> {
      LocalDate monday = call.getArgument(0);
      return Optional.of(OfficeWeek.builder().monday(monday).officeDay(monday).build());
    });

    CommuteDelivery delivery = service.sendComingWeek();

    ArgumentCaptor<LocalDate> monday = ArgumentCaptor.forClass(LocalDate.class);
    verify(officeDayService).checkWeek(monday.capture());
    LocalDate today = LocalDate.now(ZoneId.of("Europe/Stockholm"));
    assertThat(monday.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
    assertThat(monday.getValue()).isAfter(today).isBeforeOrEqualTo(today.plusDays(7));
    assertThat(delivery.message().title()).isEqualTo("🗓️ Kontorsdagar: mån");
    assertThat(delivery.sent()).isTrue();
    verify(pushoverProvider).sendOfficeWeek(delivery.message());
  }

  @Test
  void anUnreadableCalendarIsSaidSo() {
    when(officeDayService.checkWeek(any())).thenReturn(Optional.empty());

    assertThat(service.sendComingWeek().message().title()).isEqualTo("⚠️ Kalendern gick inte att läsa");
  }

  @Test
  void anUnexpectedErrorIsSentAsUnreadable() {
    when(officeDayService.checkWeek(any())).thenThrow(new IllegalStateException("secret details"));

    CommuteDelivery delivery = service.sendComingWeek();

    assertThat(delivery.message().title()).isEqualTo("⚠️ Kalendern gick inte att läsa");
    assertThat(delivery.message().text()).doesNotContain("secret");
    verify(pushoverProvider).sendOfficeWeek(delivery.message());
  }
}
