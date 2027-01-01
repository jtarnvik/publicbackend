package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeCalendarEvent;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeDay;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeWeek;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.icloud.OfficeCalendarProvider;
import com.tarnvik.publicbackend.commuter.service.util.OfficeCalendarUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Knows which days the administrator goes to the office: those with an event of a certain title in the calendar. */
@Service
@Slf4j
public class OfficeDayService {
  private static final int WORKDAYS = 5;

  private final OfficeCalendarProvider officeCalendarProvider;
  private final String marker;

  public OfficeDayService(OfficeCalendarProvider officeCalendarProvider,
                          @Value("${app.commute.calendar-marker}") String marker) {
    this.officeCalendarProvider = officeCalendarProvider;
    this.marker = marker;
  }

  /**
   * Reads the calendar every time, so a day that was added a moment ago counts.
   * <p>
   * Without a calendar every day is an office day, which leaves it to the schedules to decide. A calendar without a
   * marker to look for is a mistake in the configuration and gives unknown, since no event could ever match.
   */
  public OfficeDay check(LocalDate date) {
    if (!officeCalendarProvider.isConfigured()) {
      return OfficeDay.YES;
    }
    return fetchEvents()
      .map(events -> events.stream().anyMatch(event -> event.covers(date) && isMarked(event)))
      .map(office -> office ? OfficeDay.YES : OfficeDay.NO)
      .orElse(OfficeDay.UNKNOWN);
  }

  /** @return empty if the calendar can't be read, or if there is none */
  public Optional<OfficeWeek> checkWeek(LocalDate monday) {
    if (!officeCalendarProvider.isConfigured()) {
      log.error("There is no office calendar to read: app.commute.calendar-url is not set");
      return Optional.empty();
    }
    return fetchEvents().map(events -> toWeek(monday, events));
  }

  private OfficeWeek toWeek(LocalDate monday, List<OfficeCalendarEvent> events) {
    List<LocalDate> days = monday.datesUntil(monday.plusDays(WORKDAYS)).toList();
    return OfficeWeek.builder()
      .monday(monday)
      .officeDays(days.stream()
        .filter(day -> events.stream().anyMatch(event -> event.covers(day) && isMarked(event))).toList())
      .unknownTitles(events.stream()
        .filter(event -> !isMarked(event) && days.stream().anyMatch(event::covers))
        .map(event -> event.getTitle().isBlank() ? "(utan namn)" : event.getTitle().strip())
        .distinct().toList())
      // Whenever it started, since the occurrences that do not count could be in this week.
      .repeating(events.stream().anyMatch(event -> event.isRepeating() && isMarked(event)))
      .build();
  }

  private Optional<List<OfficeCalendarEvent>> fetchEvents() {
    if (marker.isBlank()) {
      log.error("There is an office calendar, but app.commute.calendar-marker is not set");
      return Optional.empty();
    }
    return officeCalendarProvider.fetchEvents();
  }

  private boolean isMarked(OfficeCalendarEvent event) {
    return OfficeCalendarUtil.hasTitle(event, marker);
  }
}
