package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeCalendarEvent;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the few parts of an iCalendar file (RFC 5545) that tell which days are office days.
 * <p>
 * <b>Anything that can't be understood is an error, never a skipped event.</b> A skipped event would look like a day
 * at home, and no report would be sent.
 */
public class OfficeCalendarUtil {
  private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

  private OfficeCalendarUtil() {}

  /** @throws IllegalArgumentException if it is not a complete calendar, or has an event that can't be understood */
  public static List<OfficeCalendarEvent> parse(String calendar) {
    // Long lines are folded: a line that starts with a space or a tab continues the one before it.
    List<String> lines = calendar.replaceAll("\r?\n[ \t]", "").strip().lines().toList();
    if (lines.isEmpty() || !isLine(lines.getFirst(), "BEGIN:VCALENDAR") || !isLine(lines.getLast(), "END:VCALENDAR")) {
      throw new IllegalArgumentException("Not a complete calendar");
    }
    List<OfficeCalendarEvent> events = new ArrayList<>();
    Map<String, String> event = null;
    boolean inAlarm = false;
    for (String line : lines) {
      if (isLine(line, "BEGIN:VEVENT")) {
        event = new HashMap<>();
      } else if (isLine(line, "END:VEVENT") && event != null) {
        if (!"CANCELLED".equalsIgnoreCase(event.get("STATUS"))) {
          events.add(toEvent(event));
        }
        event = null;
      } else if (isLine(line, "BEGIN:VALARM")) {
        // An alarm is inside its event, and can have a title of its own.
        inAlarm = true;
      } else if (isLine(line, "END:VALARM")) {
        inAlarm = false;
      } else if (event != null && !inAlarm) {
        addProperty(event, line);
      }
    }
    return events;
  }

  /** Ignores case and surrounding spaces, which are easy to get wrong on a phone. */
  public static boolean hasTitle(OfficeCalendarEvent event, String title) {
    return event.getTitle().strip().equalsIgnoreCase(title.strip());
  }

  private static boolean isLine(String line, String expected) {
    return line.strip().equalsIgnoreCase(expected);
  }

  /** {@code NAME;PARAMETER=X:VALUE}. The parameters are dropped, since the value shows by itself what it is. */
  private static void addProperty(Map<String, String> event, String line) {
    int colon = line.indexOf(':');
    if (colon > 0) {
      String name = line.substring(0, colon).split(";")[0].toUpperCase();
      event.put(name, line.substring(colon + 1).strip());
    }
  }

  private static OfficeCalendarEvent toEvent(Map<String, String> event) {
    if (!event.containsKey("DTSTART")) {
      throw new IllegalArgumentException("An event has no start");
    }
    LocalDateTime start = toLocalDateTime(event.get("DTSTART"));
    LocalDateTime end = event.containsKey("DTEND") ? toLocalDateTime(event.get("DTEND")) : start;
    // The end is when the event is over, so an all-day event ends at midnight on the day after its last day.
    LocalDate lastDay = end.isAfter(start) ? end.minusNanos(1).toLocalDate() : start.toLocalDate();
    return OfficeCalendarEvent.builder()
      .title(unescape(event.getOrDefault("SUMMARY", "")))
      .firstDay(start.toLocalDate())
      .lastDay(lastDay)
      .repeating(event.containsKey("RRULE") || event.containsKey("RDATE"))
      .build();
  }

  /** {@code 20270108}, {@code 20270108T090000} in the event's own time zone, or {@code 20270108T080000Z} in UTC. */
  private static LocalDateTime toLocalDateTime(String value) {
    try {
      if (!value.contains("T")) {
        return LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay();
      }
      if (!value.endsWith("Z")) {
        return LocalDateTime.parse(value, DATE_TIME);
      }
      Instant instant = LocalDateTime.parse(value.substring(0, value.length() - 1), DATE_TIME).toInstant(ZoneOffset.UTC);
      return GtfsTimeUtil.toLocalDate(instant).atTime(GtfsTimeUtil.toLocalTime(instant));
    } catch (DateTimeException e) {
      throw new IllegalArgumentException("An event has a date that can't be read", e);
    }
  }

  private static String unescape(String text) {
    return text.replaceAll("\\\\[nN]", " ").replaceAll("\\\\(.)", "$1");
  }
}
