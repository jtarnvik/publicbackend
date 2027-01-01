package com.tarnvik.publicbackend.commuter.port.incoming.rest.mapper;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Component
public class DateConverter {
  private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
  private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
  private static final DateTimeFormatter TIME_FORMATTER =
    DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Europe/Stockholm"));

  @DateFormat
  public String formatDateTime(LocalDateTime dateTime) {
    if (dateTime == null) {
      return null;
    }
    return dateTime.format(DATE_TIME_FORMATTER);
  }

  /** The Stockholm wall clock time of an instant, for output meant to be read by a person. */
  @LocalTimeFormat
  public String formatLocalTime(Instant instant) {
    if (instant == null) {
      return null;
    }
    return TIME_FORMATTER.format(instant);
  }

  @LocalDateFormat
  public String formatDate(LocalDate date) {
    if (date == null) {
      return null;
    }
    return date.format(DATE_FORMATTER);
  }

  /**
   * An instant as epoch seconds, for times the browser is going to do arithmetic on rather than display.
   * Zero for null, which no caller can produce today — the alternative is a boxed {@code Long} that every
   * consumer would then have to null-check.
   */
  @EpochSeconds
  public long toEpochSeconds(Instant instant) {
    if (instant == null) {
      return 0;
    }
    return instant.getEpochSecond();
  }

  /** A {@code create_date}, which holds the JVM's local time. Those columns are never null. */
  @EpochSeconds
  public long toEpochSeconds(LocalDateTime dateTime) {
    return dateTime.atZone(ZoneId.systemDefault()).toEpochSecond();
  }

  /**
   * A duration as whole seconds, boxed so that null survives the crossing. Unlike {@link #toEpochSeconds},
   * null here is a value a caller really can produce and really does mean something — an unknown delay, as
   * against a measured zero — so it must not be flattened to 0.
   */
  @DurationSeconds
  public Integer toSeconds(Duration duration) {
    if (duration == null) {
      return null;
    }
    return (int) duration.toSeconds();
  }
}
