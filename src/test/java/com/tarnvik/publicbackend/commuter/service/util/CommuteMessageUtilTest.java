package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CommuteMessageUtilTest {
  /** 08:00-08:30 in Stockholm. */
  private static final CommuteWindow WINDOW =
    new CommuteWindow(Instant.parse("2026-09-01T06:00:00Z"), Instant.parse("2026-09-01T06:30:00Z"));
  private static final CommuteMetro METRO = new CommuteMetro(8, 5, Duration.ofSeconds(200));

  private static CommuteAssessment part(CommuteVerdict verdict, String... reasons) {
    return CommuteAssessment.builder().verdict(verdict).reasons(List.of(reasons)).travelWindow(WINDOW).build();
  }

  private static CommuteReport.CommuteReportBuilder morning(CommuteAssessment bus, CommuteAssessment train) {
    return CommuteReport.builder().leg(CommuteLeg.MORNING).bus(bus).train(train).metro(METRO).cancellationsKnown(true)
      .verdict(CommuteVerdict.worst(bus.getVerdict(), train.getVerdict()));
  }

  private static CommuteReport.CommuteReportBuilder afternoon(CommuteAssessment train) {
    return CommuteReport.builder().leg(CommuteLeg.AFTERNOON).train(train).metro(METRO).cancellationsKnown(true)
      .verdict(train.getVerdict());
  }

  @Test
  void greenIsShort() {
    CommuteMessage message = CommuteMessageUtil.toMessage(
      morning(part(CommuteVerdict.GREEN, "a"), part(CommuteVerdict.GREEN, "b")).build());

    assertThat(message.title()).isEqualTo("🟢 Till jobbet: ser bra ut");
    assertThat(message.text()).isEqualTo("Buss 08:00-08:30: ser bra ut\nTåg 08:00-08:30: ser bra ut");
  }

  @Test
  void aProblemGivesTheReasonsForBothParts() {
    CommuteMessage message = CommuteMessageUtil.toMessage(
      morning(part(CommuteVerdict.GREEN, "a"), part(CommuteVerdict.YELLOW, "b", "c")).build());

    assertThat(message.title()).isEqualTo("🟡 Till jobbet: räkna med strul");
    assertThat(message.text()).isEqualTo("Buss 08:00-08:30: a\nTåg 08:00-08:30: b, c");
  }

  @Test
  void redTrainsBringUpTheMetro() {
    CommuteMessage message = CommuteMessageUtil.toMessage(afternoon(part(CommuteVerdict.RED, "a")).build());

    assertThat(message.title()).isEqualTo("🔴 Hem: stora problem");
    assertThat(message.text())
      .isEqualTo("Tåg 08:00-08:30: a\nTunnelbana: 8 tåg i trafik, typisk försening 3 min (5 uppmätta)");
  }

  @Test
  void aRedBusDoesNotBringUpTheMetro() {
    CommuteMessage message = CommuteMessageUtil.toMessage(
      morning(part(CommuteVerdict.RED, "a"), part(CommuteVerdict.GREEN, "b")).build());

    assertThat(message.text()).doesNotContain("Tunnelbana");
  }

  @Test
  void anUnmeasuredMetroIsNotCalledPunctual() {
    CommuteReport.CommuteReportBuilder report = afternoon(part(CommuteVerdict.RED, "a"));

    assertThat(CommuteMessageUtil.toMessage(report.metro(new CommuteMetro(3, 0, null)).build()).text())
      .endsWith("Tunnelbana: 3 tåg i trafik, försening okänd");
    assertThat(CommuteMessageUtil.toMessage(report.metro(new CommuteMetro(0, 0, null)).build()).text())
      .endsWith("Tunnelbana: inga tåg syns i trafik");
  }

  @Test
  void unknownGivesTheReasonAndMissingCancellationsAreMentioned() {
    CommuteMessage message = CommuteMessageUtil.toMessage(
      afternoon(part(CommuteVerdict.UNKNOWN, "ingen livedata")).cancellationsKnown(false).build());

    assertThat(message.title()).isEqualTo("⚪ Hem: går inte att bedöma");
    assertThat(message.text())
      .isEqualTo("Tåg 08:00-08:30: ingen livedata\nUppgifter om inställda avgångar saknas.");
  }
}
