package com.tarnvik.publicbackend.commuter;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteGap;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTripStatus;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWeather;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.model.domain.repository.SavedCommuteReportRepository;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.claude.ClaudeProvider;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class SavedCommuteReportTest {
  private static final Instant NOW = Instant.parse("2026-09-01T06:00:00Z");
  private static final CommuteWindow WINDOW = new CommuteWindow(NOW, NOW.plus(Duration.ofMinutes(30)));
  private static final CommuteMessage MESSAGE = new CommuteMessage("🟡 Till jobbet: räkna med strul", "Buss: a\nTåg: b");

  @Autowired SavedCommuteReportRepository repository;

  @MockitoBean ClaudeProvider claudeProvider;
  @MockitoBean PushoverProvider pushoverProvider;

  @AfterEach
  void cleanup() {
    repository.deleteAll();
  }

  private SavedCommuteReport saveAndReload(CommuteReport report, CommuteReportKind kind, boolean sent) {
    Long id = repository.save(SavedCommuteReport.from(report, kind, MESSAGE, sent)).getId();
    return repository.findById(id).orElseThrow();
  }

  private static CommuteAssessment part(CommuteVerdict verdict) {
    return CommuteAssessment.builder().verdict(verdict).reasons(List.of("a")).travelWindow(WINDOW).build();
  }

  private static CommuteAssessment trainWithEverything(int tripCount) {
    CommuteTrip trip = CommuteTrip.builder()
      .tripId("14010000656749468").line("43X").destination("Västerhaninge").status(CommuteTripStatus.ON_ITS_WAY)
      .scheduled(NOW).expected(NOW.plusSeconds(90)).delay(Duration.ofSeconds(90))
      .build();
    return part(CommuteVerdict.YELLOW).toBuilder()
      .tripCounts(Map.of(CommuteTripStatus.ON_ITS_WAY, (long) tripCount))
      .gaps(List.of(new CommuteGap(WINDOW, Duration.ofMinutes(15), Duration.ofMinutes(22))))
      .trips(Collections.nCopies(tripCount, trip))
      .build();
  }

  @Test
  void aMorningReportIsSavedWithItsVerdictsAndMessage() {
    CommuteReport report = CommuteReport.builder().leg(CommuteLeg.MORNING).createdAt(NOW).verdict(CommuteVerdict.YELLOW)
      .bus(part(CommuteVerdict.GREEN)).train(trainWithEverything(1)).metro(new CommuteMetro(8, 5, Duration.ofSeconds(20)))
      .cancellationsKnown(true).build();

    SavedCommuteReport saved = saveAndReload(report, CommuteReportKind.SCHEDULED, true);

    assertThat(saved.getId()).isGreaterThanOrEqualTo(10000);
    assertThat(saved.getLeg()).isEqualTo(CommuteLeg.MORNING);
    assertThat(saved.getKind()).isEqualTo(CommuteReportKind.SCHEDULED);
    assertThat(saved.getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
    assertThat(saved.getBusVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(saved.getTrainVerdict()).isEqualTo(CommuteVerdict.YELLOW);
    assertThat(saved.isSent()).isTrue();
    assertThat(saved.getMessage()).isEqualTo("🟡 Till jobbet: räkna med strul\nBuss: a\nTåg: b");
    assertThat(saved.getCreateDate()).isNotNull();
    assertThat(saved.getLatestUpdate()).isNotNull();
  }

  @Test
  void anAfternoonReportHasNoBusVerdict() {
    CommuteReport report = CommuteReport.builder().leg(CommuteLeg.AFTERNOON).createdAt(NOW)
      .verdict(CommuteVerdict.UNKNOWN).train(CommuteAssessment.unknown("ingen livedata")).build();

    SavedCommuteReport saved = saveAndReload(report, CommuteReportKind.MANUAL, false);

    assertThat(saved.getBusVerdict()).isNull();
    assertThat(saved.getTrainVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
    assertThat(saved.isSent()).isFalse();
  }

  /** Far more trips than a real report has, to show that the size of the column is no concern. */
  @Test
  void theDetailsHoldEveryTripAndGapInAReadableForm() {
    CommuteReport report = CommuteReport.builder().leg(CommuteLeg.AFTERNOON).createdAt(NOW)
      .verdict(CommuteVerdict.YELLOW).train(trainWithEverything(500))
      .weather(CommuteWeather.builder().window(WINDOW).minTemperature(-3.5).snow(true).build()).build();

    JsonNode details = new ObjectMapper().readTree(saveAndReload(report, CommuteReportKind.RECHECK, true).getDetails());

    assertThat(details.get("createdAt").asString()).isEqualTo("2026-09-01T06:00:00Z");
    assertThat(details.get("bus").isNull()).isTrue();
    JsonNode train = details.get("train");
    assertThat(train.get("tripCounts").get("ON_ITS_WAY").asInt()).isEqualTo(500);
    assertThat(train.get("gaps").get(0).get("expected").asString()).isEqualTo("PT22M");
    assertThat(train.get("trips").size()).isEqualTo(500);
    JsonNode trip = train.get("trips").get(0);
    assertThat(trip.get("destination").asString()).isEqualTo("Västerhaninge");
    assertThat(trip.get("delay").asString()).isEqualTo("PT1M30S");
    assertThat(trip.get("delaySource").isNull()).isTrue();
    JsonNode weather = details.get("weather");
    assertThat(weather.get("minTemperature").asDouble()).isEqualTo(-3.5);
    assertThat(weather.get("maxWind").isNull()).isTrue();
    assertThat(weather.get("snow").asBoolean()).isTrue();
  }

  private SavedCommuteReport saveMorning(CommuteVerdict verdict, CommuteReportKind kind, boolean sent) {
    CommuteReport report = CommuteReport.builder().leg(CommuteLeg.MORNING).createdAt(NOW).verdict(verdict)
      .bus(part(verdict)).train(part(verdict)).build();
    return saveAndReload(report, kind, sent);
  }

  private Optional<SavedCommuteReport> latestSent(CommuteLeg leg, LocalDateTime earliest) {
    return repository.findFirstByLegAndSentTrueAndKindNotAndCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
      leg, CommuteReportKind.MANUAL, earliest);
  }

  @Test
  void theLatestSentReportIsFoundAmongUnsentAndManualOnes() {
    saveMorning(CommuteVerdict.GREEN, CommuteReportKind.SCHEDULED, true);
    SavedCommuteReport expected = saveMorning(CommuteVerdict.YELLOW, CommuteReportKind.RECHECK, true);
    saveMorning(CommuteVerdict.RED, CommuteReportKind.RECHECK, false);
    saveMorning(CommuteVerdict.RED, CommuteReportKind.MANUAL, true);

    LocalDateTime created = expected.getCreateDate();

    assertThat(latestSent(CommuteLeg.MORNING, created.minusHours(1))).get()
      .extracting(SavedCommuteReport::getId).isEqualTo(expected.getId());
    assertThat(latestSent(CommuteLeg.MORNING, created.plusHours(1))).isEmpty();
    assertThat(latestSent(CommuteLeg.AFTERNOON, created.minusHours(1))).isEmpty();
  }
}
