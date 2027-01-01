package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeDay;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.icloud.OfficeCalendarProvider;
import com.tarnvik.publicbackend.commuter.service.util.OfficeCalendarUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/** Knows which days the administrator goes to the office: those with an event of a certain title in the calendar. */
@Service
@Slf4j
public class OfficeDayService {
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
    if (marker.isBlank()) {
      log.error("There is an office calendar, but app.commute.calendar-marker is not set");
      return OfficeDay.UNKNOWN;
    }
    return officeCalendarProvider.fetchEvents()
      .map(events -> events.stream().anyMatch(event -> event.covers(date) && OfficeCalendarUtil.hasTitle(event, marker)))
      .map(office -> office ? OfficeDay.YES : OfficeDay.NO)
      .orElse(OfficeDay.UNKNOWN);
  }
}
