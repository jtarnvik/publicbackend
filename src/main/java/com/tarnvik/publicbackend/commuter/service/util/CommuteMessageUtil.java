package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWeather;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns a report into the message that is sent.
 * <p>
 * The boarding times are always included. They come from the environment and fall back to placeholders, so a
 * forgotten variable would otherwise give confident answers about the wrong time of day.
 */
public class CommuteMessageUtil {
  private static final Locale SWEDISH = Locale.of("sv", "SE");

  /** Less than this is written as 0,0 mm, so it is called dry instead. */
  private static final double LEAST_PRECIPITATION = 0.05;

  private CommuteMessageUtil() {}

  public static CommuteMessage toMessage(CommuteReport report) {
    return new CommuteMessage(title(report, name(report.getLeg())), text(report));
  }

  /** For a verdict that replaces one sent earlier, so that the two aren't taken for the same message. */
  public static CommuteMessage toChangedMessage(CommuteReport report) {
    return new CommuteMessage(title(report, "Ändrat! " + name(report.getLeg())), text(report));
  }

  private static String text(CommuteReport report) {
    boolean green = report.getVerdict() == CommuteVerdict.GREEN;
    List<String> lines = new ArrayList<>();
    if (report.getBus() != null) {
      lines.add(describe("Buss", report.getBus(), green));
    }
    lines.add(describe("Tåg", report.getTrain(), green));
    if (report.getTrain().getVerdict() == CommuteVerdict.RED) {
      lines.add(describe(report.getMetro()));
    }
    if (!report.isCancellationsKnown()) {
      lines.add("Uppgifter om inställda avgångar saknas.");
    }
    if (report.getLeg() == CommuteLeg.AFTERNOON) {
      lines.add(describe(report.getWeather()));
    }
    return String.join("\n", lines);
  }

  /** For when there is no report to describe. */
  public static CommuteMessage failureMessage(CommuteLeg leg) {
    return new CommuteMessage("⚠️ %s: ingen rapport".formatted(name(leg)), "Rapporten kunde inte skapas.");
  }

  /** For a report that may be about a day at home, so that nobody wonders why it was sent. */
  public static CommuteMessage withCalendarWarning(CommuteMessage message) {
    return new CommuteMessage(message.title(),
      message.text() + "\nKalendern gick inte att läsa, så rapporten skickas för säkerhets skull.");
  }

  private static String name(CommuteLeg leg) {
    return leg == CommuteLeg.MORNING ? "Till jobbet" : "Hem";
  }

  private static String title(CommuteReport report, String leg) {
    return switch (report.getVerdict()) {
      case GREEN -> "🟢 %s: ser bra ut".formatted(leg);
      case UNKNOWN -> "⚪ %s: går inte att bedöma".formatted(leg);
      case YELLOW -> "🟡 %s: räkna med strul".formatted(leg);
      case RED -> "🔴 %s: stora problem".formatted(leg);
    };
  }

  /** The numbers are left out when all is well, but given for both parts as soon as either has a problem. */
  private static String describe(String name, CommuteAssessment assessment, boolean green) {
    String details = green ? "ser bra ut" : String.join(", ", assessment.getReasons());
    return "%s %s: %s".formatted(name, describe(assessment.getTravelWindow()), details);
  }

  private static String describe(CommuteWindow window) {
    return clock(window.from()) + "-" + clock(window.to());
  }

  private static String clock(Instant instant) {
    return GtfsTimeUtil.toLocalTime(instant).truncatedTo(ChronoUnit.MINUTES).toString();
  }

  private static String describe(CommuteMetro metro) {
    if (metro.vehicles() == 0) {
      return "Tunnelbana: inga tåg syns i trafik";
    }
    if (metro.medianDelay() == null) {
      return "Tunnelbana: %d tåg i trafik, försening okänd".formatted(metro.vehicles());
    }
    long minutes = Math.max(0, metro.medianDelay().toMinutes());
    return "Tunnelbana: %d tåg i trafik, typisk försening %d min (%d uppmätta)".formatted(
      metro.vehicles(), minutes, metro.measured());
  }

  private static String describe(CommuteWeather weather) {
    if (weather == null) {
      return "Promenaden: väderprognos saknas";
    }
    return "Promenaden %s: %s, %s, %s".formatted(
      describe(weather.getWindow()), temperature(weather), wind(weather), precipitation(weather));
  }

  private static String temperature(CommuteWeather weather) {
    if (weather.getMinTemperature() == null) {
      return "temperatur okänd";
    }
    long min = Math.round(weather.getMinTemperature());
    long max = Math.round(weather.getMaxTemperature());
    if (min == max) {
      return "%d°".formatted(min);
    }
    // A dash next to a minus sign is hard to read.
    return min < 0 ? "%d till %d°".formatted(min, max) : "%d-%d°".formatted(min, max);
  }

  private static String wind(CommuteWeather weather) {
    if (weather.getMaxWind() == null) {
      return "vind okänd";
    }
    String wind = "vind %d m/s".formatted(Math.round(weather.getMaxWind()));
    return weather.getMaxGust() == null ? wind : wind + " (byar %d)".formatted(Math.round(weather.getMaxGust()));
  }

  private static String precipitation(CommuteWeather weather) {
    if (weather.getPrecipitation() == null) {
      return "nederbörd okänd";
    }
    long probability = weather.getPrecipitationProbability() == null ? 0 : Math.round(weather.getPrecipitationProbability());
    if (weather.getPrecipitation() < LEAST_PRECIPITATION) {
      return probability == 0 ? "uppehåll" : "uppehåll (%d %% risk för nederbörd)".formatted(probability);
    }
    // The amount is melted water, which for snow is far less than what ends up on the ground.
    String format = weather.isSnow() ? "snö motsvarande %.1f mm regn" : "regn %.1f mm";
    String amount = String.format(SWEDISH, format, weather.getPrecipitation());
    return probability == 0 ? amount : amount + " (%d %%)".formatted(probability);
  }
}
