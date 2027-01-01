package com.tarnvik.publicbackend.commuter;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteFeedback;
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
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.DelaySource;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.claude.ClaudeProvider;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import com.tarnvik.publicbackend.commuter.service.util.GtfsTimeUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommuteReportHistoryEndpointTest {
  private static final String REPORTS = "/api/admin/commute/reports";

  /** 12:00 in Stockholm. */
  private static final Instant NOON = Instant.parse("2026-09-01T10:00:00Z");
  private static final CommuteWindow WINDOW = new CommuteWindow(NOON, NOON.plusSeconds(60));

  @Autowired MockMvc mockMvc;
  @Autowired SavedCommuteReportRepository repository;
  @Autowired JdbcTemplate jdbcTemplate;
  @MockitoBean ClaudeProvider claudeProvider;
  @MockitoBean PushoverProvider pushoverProvider;

  @AfterEach
  void cleanup() {
    repository.deleteAll();
  }

  private static RequestPostProcessor admin() {
    return oauth2Login().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private static CommuteReport report() {
    CommuteTrip trip = CommuteTrip.builder().tripId("t1").line("43").destination("Bålsta")
      .status(CommuteTripStatus.ON_ITS_WAY).scheduled(NOON).expected(NOON.plusSeconds(90)).delay(Duration.ofSeconds(90))
      .delaySource(DelaySource.TRIP_UPDATES).build();
    CommuteAssessment train = CommuteAssessment.builder().verdict(CommuteVerdict.YELLOW).reasons(List.of("because"))
      .travelWindow(WINDOW).tripCounts(Map.of(CommuteTripStatus.ON_ITS_WAY, 1L)).unknownDelays(2)
      .gaps(List.of(new CommuteGap(WINDOW, Duration.ofMinutes(10), Duration.ofMinutes(20))))
      .trips(List.of(trip)).build();
    return CommuteReport.builder().leg(CommuteLeg.AFTERNOON).createdAt(NOON).verdict(CommuteVerdict.YELLOW).train(train)
      .metro(new CommuteMetro(3, 2, Duration.ofSeconds(30)))
      .weather(CommuteWeather.builder().window(WINDOW).maxWind(4.5).snow(true).build())
      .cancellationsKnown(true).build();
  }

  private Long save() {
    return repository.save(SavedCommuteReport.from(
      report(), CommuteReportKind.SCHEDULED, new CommuteMessage("🟡 title", "text"), true)).getId();
  }

  /** The timestamp is set by Hibernate and can't be changed through the entity. */
  private Long saveAt(LocalDateTime createDate) {
    Long id = save();
    jdbcTemplate.update("UPDATE commute_report SET create_date = ? WHERE id = ?", createDate, id);
    return id;
  }

  private Long saveWithDetails(String details) {
    Long id = save();
    jdbcTemplate.update("UPDATE commute_report SET details = ? WHERE id = ?", details, id);
    return id;
  }

  private ResultActions getDetails(Long id) throws Exception {
    return mockMvc.perform(get(REPORTS + "/" + id).with(admin()));
  }

  private ResultActions putFeedback(Long id, String body) throws Exception {
    return mockMvc.perform(put(REPORTS + "/" + id + "/feedback").contentType(MediaType.APPLICATION_JSON).content(body)
      .with(admin()));
  }

  @Test
  void theListHoldsTenDaysWithTheNewestFirst() throws Exception {
    LocalDate today = GtfsTimeUtil.toLocalDate(Instant.now());
    LocalDateTime earliest = GtfsTimeUtil.startOfDayInJvmTime(today.minusDays(9));
    Long tooOld = saveAt(earliest.minusSeconds(1));
    Long newest = save();
    Long oldest = saveAt(earliest);

    mockMvc.perform(get(REPORTS).with(admin()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$[*].id").value(contains(newest.intValue(), oldest.intValue())));
    mockMvc.perform(get(REPORTS).param("days", "11").with(admin()))
      .andExpect(jsonPath("$[2].id").value(tooOld));
  }

  @Test
  void aRowInTheListIsLight() throws Exception {
    LocalDateTime createDate = LocalDateTime.now().withNano(0);
    saveAt(createDate);

    mockMvc.perform(get(REPORTS).with(admin()))
      .andExpect(jsonPath("$[0].createdAt").value(createDate.atZone(ZoneId.systemDefault()).toEpochSecond()))
      .andExpect(jsonPath("$[0].leg").value("AFTERNOON"))
      .andExpect(jsonPath("$[0].kind").value("SCHEDULED"))
      .andExpect(jsonPath("$[0].verdict").value("YELLOW"))
      .andExpect(jsonPath("$[0].busVerdict").isEmpty())
      .andExpect(jsonPath("$[0].trainVerdict").value("YELLOW"))
      .andExpect(jsonPath("$[0].sent").value(true))
      .andExpect(jsonPath("$[0].message").value("🟡 title\ntext"))
      .andExpect(jsonPath("$[0].feedback").isEmpty())
      .andExpect(jsonPath("$[0].details").doesNotExist());
  }

  @Test
  void theNumberOfDaysHasLimits() throws Exception {
    mockMvc.perform(get(REPORTS).param("days", "0").with(admin())).andExpect(status().isBadRequest());
    mockMvc.perform(get(REPORTS).param("days", "366").with(admin())).andExpect(status().isBadRequest());
  }

  @Test
  void theDetailsSurviveBeingSaved() throws Exception {
    Long id = save();

    assertThat(repository.findById(id).orElseThrow().readDetails()).isEqualTo(report());
    getDetails(id)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.summary.id").value(id))
      .andExpect(jsonPath("$.report.createdAt").value("12:00:00"))
      .andExpect(jsonPath("$.report.train.gaps[0].expectedSeconds").value(1200))
      .andExpect(jsonPath("$.report.train.trips[0].expected").value("12:01:30"))
      .andExpect(jsonPath("$.report.weather.maxWind").value(4.5));
  }

  @Test
  void detailsFromAnotherVersionAreReadAsFarAsPossible() throws Exception {
    Long id = saveWithDetails("""
      {"leg": "AFTERNOON", "verdict": "PURPLE", "retired": {"a": 1}, "cancellationsKnown": null,
       "train": {"verdict": "GREEN", "reasons": ["because"], "trips": [{"line": "43", "status": "TELEPORTED"}]}}
      """);

    getDetails(id)
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.report.verdict").isEmpty())
      .andExpect(jsonPath("$.report.metro").isEmpty())
      .andExpect(jsonPath("$.report.cancellationsKnown").value(false))
      .andExpect(jsonPath("$.report.train.verdict").value("GREEN"))
      .andExpect(jsonPath("$.report.train.gaps").isEmpty())
      .andExpect(jsonPath("$.report.train.trips[0].line").value("43"))
      .andExpect(jsonPath("$.report.train.trips[0].status").isEmpty());
  }

  @Test
  void unreadableDetailsStillGiveTheMessage() throws Exception {
    getDetails(saveWithDetails("not json"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.summary.message").value("🟡 title\ntext"))
      .andExpect(jsonPath("$.report").isEmpty());
  }

  @Test
  void feedbackCanBeGivenAndTakenBack() throws Exception {
    Long id = save();

    putFeedback(id, "{\"feedback\": \"WORSE\"}").andExpect(status().isOk());
    assertThat(repository.findById(id).orElseThrow().getFeedback()).isEqualTo(CommuteFeedback.WORSE);
    getDetails(id).andExpect(jsonPath("$.summary.feedback").value("WORSE"));

    putFeedback(id, "{\"feedback\": null}").andExpect(status().isOk());
    assertThat(repository.findById(id).orElseThrow().getFeedback()).isNull();
  }

  @Test
  void unknownFeedbackIsRefused() throws Exception {
    putFeedback(save(), "{\"feedback\": \"MEH\"}").andExpect(status().isBadRequest());
  }

  @Test
  void aReportThatDoesNotExistIsNotFound() throws Exception {
    getDetails(1L).andExpect(status().isNotFound());
    putFeedback(1L, "{\"feedback\": \"WORSE\"}").andExpect(status().isNotFound());
  }

  @Test
  void nobodyElseGetsIn() throws Exception {
    Long id = save();
    String body = "{\"feedback\": \"WORSE\"}";

    mockMvc.perform(get(REPORTS).with(oauth2Login())).andExpect(status().isForbidden());
    mockMvc.perform(get(REPORTS + "/" + id).with(oauth2Login())).andExpect(status().isForbidden());
    mockMvc.perform(put(REPORTS + "/" + id + "/feedback").contentType(MediaType.APPLICATION_JSON).content(body)
      .with(oauth2Login())).andExpect(status().isForbidden());

    mockMvc.perform(get(REPORTS)).andExpect(status().isUnauthorized());
    mockMvc.perform(get(REPORTS + "/" + id)).andExpect(status().isUnauthorized());
    mockMvc.perform(put(REPORTS + "/" + id + "/feedback").contentType(MediaType.APPLICATION_JSON).content(body))
      .andExpect(status().isUnauthorized());

    assertThat(repository.findById(id).orElseThrow().getFeedback()).isNull();
  }
}
