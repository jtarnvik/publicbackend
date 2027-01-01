package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeCalendarEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OfficeCalendarUtilTest {
  /** With the line endings of the real thing. */
  private static String calendar(String content) {
    return ("BEGIN:VCALENDAR\nVERSION:2.0\n" + content.strip() + "\nEND:VCALENDAR\n").replace("\n", "\r\n");
  }

  private static OfficeCalendarEvent parseOne(String properties) {
    List<OfficeCalendarEvent> events = OfficeCalendarUtil.parse(
      calendar("BEGIN:VEVENT\n" + properties.strip() + "\nEND:VEVENT"));
    assertThat(events).hasSize(1);
    return events.getFirst();
  }

  private static OfficeCalendarEvent event(String title, String firstDay, String lastDay) {
    return OfficeCalendarEvent.builder()
      .title(title).firstDay(LocalDate.parse(firstDay)).lastDay(LocalDate.parse(lastDay)).build();
  }

  @Test
  void allDayEventsEndTheDayBeforeTheirEndAndTheOrderOfTheLinesDoesNotMatter() {
    String calendar = calendar("""
      BEGIN:VEVENT
      DTEND;VALUE=DATE:20270114
      DTSTART;VALUE=DATE:20270111
      SUMMARY:OFFICE
      END:VEVENT
      BEGIN:VEVENT
      SUMMARY:OFFICE
      DTSTART;VALUE=DATE:20270108
      DTEND;VALUE=DATE:20270109
      END:VEVENT
      """);

    assertThat(OfficeCalendarUtil.parse(calendar)).containsExactly(
      event("OFFICE", "2027-01-11", "2027-01-13"), event("OFFICE", "2027-01-08", "2027-01-08"));
  }

  @Test
  void anEventCanCrossAMonthAndAYear() {
    OfficeCalendarEvent event = parseOne("DTSTART;VALUE=DATE:20271230\nDTEND;VALUE=DATE:20280102\nSUMMARY:OFFICE");

    assertThat(event.covers(LocalDate.parse("2027-12-29"))).isFalse();
    assertThat(event.covers(LocalDate.parse("2027-12-30"))).isTrue();
    assertThat(event.covers(LocalDate.parse("2028-01-01"))).isTrue();
    assertThat(event.covers(LocalDate.parse("2028-01-02"))).isFalse();
  }

  @Test
  void anEventWithoutAnEndCoversOneDay() {
    assertThat(parseOne("DTSTART;VALUE=DATE:20270108\nSUMMARY:OFFICE")).isEqualTo(event("OFFICE", "2027-01-08", "2027-01-08"));
  }

  @Test
  void anEventWithTimesCoversTheDayItIsOn() {
    assertThat(parseOne("DTSTART;TZID=Europe/Stockholm:20270108T090000\nDTEND;TZID=Europe/Stockholm:20270108T100000\nSUMMARY:OFFICE"))
      .isEqualTo(event("OFFICE", "2027-01-08", "2027-01-08"));
    // Half past midnight on the 8th in Stockholm.
    assertThat(parseOne("DTSTART:20270107T233000Z\nDTEND:20270108T003000Z\nSUMMARY:OFFICE"))
      .isEqualTo(event("OFFICE", "2027-01-08", "2027-01-08"));
  }

  @Test
  void aRepeatingEventIsMarkedAndKeepsItsFirstDayOnly() {
    OfficeCalendarEvent event = parseOne("DTSTART;VALUE=DATE:20270111\nDTEND;VALUE=DATE:20270112\nRRULE:FREQ=WEEKLY\nSUMMARY:OFFICE");

    assertThat(event.isRepeating()).isTrue();
    assertThat(event.covers(LocalDate.parse("2027-01-11"))).isTrue();
    assertThat(event.covers(LocalDate.parse("2027-01-18"))).isFalse();
  }

  @Test
  void foldedLinesAndEscapedCharactersAreRead() {
    assertThat(parseOne("DTSTART;VALUE=DATE:2027\n 0108\nSUMMARY;LANGUAGE=sv:Lunch\\, sed\n an: möte").getTitle())
      .isEqualTo("Lunch, sedan: möte");
  }

  @Test
  void onlyTheEventsOwnLinesCount() {
    // The time zone has a start and a rule, and the alarm has a title.
    String calendar = calendar("""
      BEGIN:VTIMEZONE
      BEGIN:DAYLIGHT
      DTSTART:19810329T020000
      RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU
      END:DAYLIGHT
      END:VTIMEZONE
      BEGIN:VEVENT
      DTSTART;VALUE=DATE:20270108
      SUMMARY:OFFICE
      BEGIN:VALARM
      SUMMARY:Alarm
      END:VALARM
      END:VEVENT
      """);

    assertThat(OfficeCalendarUtil.parse(calendar)).containsExactly(event("OFFICE", "2027-01-08", "2027-01-08"));
  }

  @Test
  void cancelledEventsAreLeftOut() {
    assertThat(OfficeCalendarUtil.parse(calendar("""
      BEGIN:VEVENT
      DTSTART;VALUE=DATE:20270108
      STATUS:CANCELLED
      SUMMARY:OFFICE
      END:VEVENT
      """))).isEmpty();
  }

  @Test
  void aCalendarWithoutEventsIsEmptyAndNotAnError() {
    assertThat(OfficeCalendarUtil.parse("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nEND:VCALENDAR\r\n")).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "",
    "<!DOCTYPE html><html></html>",
    "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART;VALUE=DATE:20270108",
    "BEGIN:VCALENDAR\nBEGIN:VEVENT\nSUMMARY:OFFICE\nEND:VEVENT\nEND:VCALENDAR",
    "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART:tomorrow\nEND:VEVENT\nEND:VCALENDAR",
    "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART;VALUE=DATE:20271301\nEND:VEVENT\nEND:VCALENDAR"})
  void whatCannotBeUnderstoodIsAnError(String calendar) {
    assertThatThrownBy(() -> OfficeCalendarUtil.parse(calendar)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void titlesAreComparedWithoutCaseAndSpaces() {
    OfficeCalendarEvent event = event(" Office ", "2027-01-08", "2027-01-08");

    assertThat(OfficeCalendarUtil.hasTitle(event, "OFFICE")).isTrue();
    assertThat(OfficeCalendarUtil.hasTitle(event, "OFICE")).isFalse();
  }
}
