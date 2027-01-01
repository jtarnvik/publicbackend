package com.tarnvik.publicbackend.commuter.model.commute;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDate;

/** One event in the calendar that marks the office days. */
@Value
@Builder
public class OfficeCalendarEvent {
  String title;
  LocalDate firstDay;
  /** The last day the event covers, so the same as the first for an event of a single day. */
  LocalDate lastDay;
  /** The days are those of the first occurrence only, since repetition is not supported. */
  boolean repeating;

  public boolean covers(LocalDate date) {
    return !date.isBefore(firstDay) && !date.isAfter(lastDay);
  }
}
