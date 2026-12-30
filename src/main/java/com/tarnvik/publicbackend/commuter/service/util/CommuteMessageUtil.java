package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a report into the message that is sent.
 * <p>
 * The boarding times are always included. They come from the environment and fall back to placeholders, so a
 * forgotten variable would otherwise give confident answers about the wrong time of day.
 */
public class CommuteMessageUtil {
  private CommuteMessageUtil() {}

  public static CommuteMessage toMessage(CommuteReport report) {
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
    return new CommuteMessage(title(report), String.join("\n", lines));
  }

  private static String title(CommuteReport report) {
    String leg = report.getLeg() == CommuteLeg.MORNING ? "Till jobbet" : "Hem";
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
}
