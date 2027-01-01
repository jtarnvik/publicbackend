package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeCalendarEvent;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeDay;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.icloud.OfficeCalendarProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OfficeDayServiceTest {
  private static final LocalDate MONDAY = LocalDate.parse("2027-01-11");

  private final OfficeCalendarProvider provider = mock(OfficeCalendarProvider.class);
  private final OfficeDayService service = new OfficeDayService(provider, "OFFICE");

  private static OfficeCalendarEvent event(String title, LocalDate firstDay, LocalDate lastDay) {
    return OfficeCalendarEvent.builder().title(title).firstDay(firstDay).lastDay(lastDay).build();
  }

  @BeforeEach
  void thereIsACalendar() {
    when(provider.isConfigured()).thenReturn(true);
  }

  @Test
  void onlyDaysWithTheMarkerAreOfficeDays() {
    when(provider.fetchEvents()).thenReturn(Optional.of(List.of(
      event("Office", MONDAY, MONDAY.plusDays(1)), event("Dentist", MONDAY.plusDays(3), MONDAY.plusDays(3)))));

    assertThat(service.check(MONDAY)).isEqualTo(OfficeDay.YES);
    assertThat(service.check(MONDAY.plusDays(1))).isEqualTo(OfficeDay.YES);
    assertThat(service.check(MONDAY.plusDays(2))).isEqualTo(OfficeDay.NO);
    assertThat(service.check(MONDAY.plusDays(3))).isEqualTo(OfficeDay.NO);
  }

  @Test
  void anEmptyCalendarIsANoButAnUnreadableOneIsUnknown() {
    when(provider.fetchEvents()).thenReturn(Optional.of(List.of()), Optional.empty());

    assertThat(service.check(MONDAY)).isEqualTo(OfficeDay.NO);
    assertThat(service.check(MONDAY)).isEqualTo(OfficeDay.UNKNOWN);
  }

  @Test
  void withoutACalendarEveryDayIsAnOfficeDay() {
    when(provider.isConfigured()).thenReturn(false);

    assertThat(service.check(MONDAY)).isEqualTo(OfficeDay.YES);
  }

  @Test
  void aCalendarWithoutAMarkerIsUnknown() {
    assertThat(new OfficeDayService(provider, " ").check(MONDAY)).isEqualTo(OfficeDay.UNKNOWN);
  }
}
