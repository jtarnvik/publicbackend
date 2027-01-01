package com.tarnvik.publicbackend.commuter.model.commute;

import lombok.Builder;
import lombok.Singular;
import lombok.Value;

import java.time.LocalDate;
import java.util.List;

/** What the calendar says about one week, Monday to Friday. */
@Value
@Builder
public class OfficeWeek {
  LocalDate monday;
  /** In order. */
  @Singular
  List<LocalDate> officeDays;
  /** Titles of events this week that mark nothing. The calendar has no other use, so they are probably misspelled. */
  @Singular
  List<String> unknownTitles;
  /** Whether an office day is entered as a repeating event, of which only the first occurrence counts. */
  boolean repeating;
}
