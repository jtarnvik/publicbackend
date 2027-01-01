package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeWeek;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Words the weekly message about which office days were found, in Swedish. */
public class OfficeWeekMessageUtil {
  private static final Locale SWEDISH = Locale.of("sv", "SE");
  private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEE", SWEDISH);
  private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d", SWEDISH);
  private static final DateTimeFormatter DAY_AND_MONTH = DateTimeFormatter.ofPattern("d MMMM", SWEDISH);

  private OfficeWeekMessageUtil() {}

  public static CommuteMessage toMessage(OfficeWeek week) {
    boolean none = week.getOfficeDays().isEmpty();
    String title = none ? "🗓️ Inga kontorsdagar inlagda" : "🗓️ Kontorsdagar: " + weekdays(week.getOfficeDays());
    List<String> lines = new ArrayList<>();
    lines.add("Gäller vecka %d, %s.".formatted(week.getMonday().get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), dates(week.getMonday())));
    if (none) {
      lines.add("Inga rapporter kommer den veckan om du inte lägger in dagar.");
    }
    if (!week.getUnknownTitles().isEmpty()) {
      lines.add("Räknas inte som kontorsdag: " + String.join(", ", week.getUnknownTitles()) + ".");
    }
    if (week.isRepeating()) {
      lines.add("Kalendern har en upprepad händelse. Bara dess första tillfälle räknas.");
    }
    return new CommuteMessage(title, String.join("\n", lines));
  }

  public static CommuteMessage unreadableMessage() {
    return new CommuteMessage("⚠️ Kalendern gick inte att läsa", "Rapporter skickas alla vardagar tills det fungerar.");
  }

  private static String weekdays(List<LocalDate> days) {
    return days.stream().map(WEEKDAY::format).collect(Collectors.joining(", "));
  }

  private static String dates(LocalDate monday) {
    LocalDate friday = monday.plusDays(4);
    return monday.getMonth() == friday.getMonth()
      ? DAY.format(monday) + "-" + DAY_AND_MONTH.format(friday)
      : DAY_AND_MONTH.format(monday) + " - " + DAY_AND_MONTH.format(friday);
  }
}
