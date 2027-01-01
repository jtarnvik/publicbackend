package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeCalendarEvent;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeDay;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeWeek;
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

  @Test
  void aWeekIsMondayToFridayWithItsDaysInOrder() {
    when(provider.fetchEvents()).thenReturn(Optional.of(List.of(
      event("OFFICE", MONDAY.plusDays(3), MONDAY.plusDays(5)),
      event("OFFICE", MONDAY.minusDays(3), MONDAY),
      event("OFICE", MONDAY.plusDays(1), MONDAY.plusDays(1)),
      event("Next week", MONDAY.plusDays(7), MONDAY.plusDays(7)))));

    assertThat(service.checkWeek(MONDAY)).contains(OfficeWeek.builder().monday(MONDAY)
      .officeDay(MONDAY).officeDay(MONDAY.plusDays(3)).officeDay(MONDAY.plusDays(4))
      .unknownTitle("OFICE").build());
  }

  @Test
  void aRepeatingOfficeDayIsPointedOutEvenWhenItStartedLongAgo() {
    when(provider.fetchEvents()).thenReturn(Optional.of(List.of(OfficeCalendarEvent.builder()
      .title("OFFICE").firstDay(MONDAY.minusWeeks(8)).lastDay(MONDAY.minusWeeks(8)).repeating(true).build())));

    assertThat(service.checkWeek(MONDAY)).contains(OfficeWeek.builder().monday(MONDAY).repeating(true).build());
  }

  @Test
  void aWeekThatCannotBeReadIsEmpty() {
    when(provider.fetchEvents()).thenReturn(Optional.empty());
    assertThat(service.checkWeek(MONDAY)).isEmpty();

    when(provider.isConfigured()).thenReturn(false);
    assertThat(service.checkWeek(MONDAY)).isEmpty();
  }
}
