package com.tarnvik.publicbackend.commuter;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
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
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.claude.ClaudeProvider;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import com.tarnvik.publicbackend.commuter.service.CommuteReportService;
import com.tarnvik.publicbackend.commuter.service.CommuteService;
import com.tarnvik.publicbackend.commuter.service.OfficeWeekService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommuteEndpointTest {
  private static final Instant NOON = Instant.parse("2026-09-01T10:00:00Z");

  @Autowired MockMvc mockMvc;
  @MockitoBean CommuteService commuteService;
  @MockitoBean CommuteReportService commuteReportService;
  @MockitoBean OfficeWeekService officeWeekService;
  @MockitoBean ClaudeProvider claudeProvider;
  @MockitoBean PushoverProvider pushoverProvider;

  private static RequestPostProcessor admin() {
    return oauth2Login().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  @Test
  void anAdminGetsTheVerdictAndTheNumbersBehindIt() throws Exception {
    CommuteAssessment train = CommuteAssessment.builder()
      .verdict(CommuteVerdict.YELLOW)
      .reasons(List.of("because"))
      .travelWindow(new CommuteWindow(NOON, NOON.plusSeconds(120)))
      .tripCounts(Map.of(CommuteTripStatus.MISSING, 1L))
      .gaps(List.of(new CommuteGap(new CommuteWindow(NOON, NOON.plusSeconds(60)), Duration.ofMinutes(10),
        Duration.ofMinutes(20))))
      .trips(List.of(CommuteTrip.builder().tripId("t1").line("43").status(CommuteTripStatus.MISSING)
        .scheduled(NOON).build()))
      .build();
    when(commuteService.createReport(CommuteLeg.AFTERNOON)).thenReturn(CommuteReport.builder()
      .leg(CommuteLeg.AFTERNOON).createdAt(NOON).verdict(CommuteVerdict.YELLOW).train(train)
      .metro(new CommuteMetro(3, 0, null))
      .weather(CommuteWeather.builder().window(new CommuteWindow(NOON, NOON.plusSeconds(60))).maxWind(4.5).build())
      .cancellationsKnown(true).build());

    mockMvc.perform(get("/api/admin/commute").param("leg", "AFTERNOON").with(admin()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.verdict").value("YELLOW"))
      .andExpect(jsonPath("$.createdAt").value("12:00:00"))
      .andExpect(jsonPath("$.bus").isEmpty())
      .andExpect(jsonPath("$.train.travelWindow.to").value("12:02:00"))
      .andExpect(jsonPath("$.train.tripCounts.MISSING").value(1))
      .andExpect(jsonPath("$.train.gaps[0].window.to").value("12:01:00"))
      .andExpect(jsonPath("$.train.gaps[0].expectedSeconds").value(1200))
      .andExpect(jsonPath("$.train.trips[0].scheduled").value("12:00:00"))
      .andExpect(jsonPath("$.train.trips[0].delaySeconds").isEmpty())
      .andExpect(jsonPath("$.metro.medianDelaySeconds").isEmpty())
      .andExpect(jsonPath("$.weather.window.to").value("12:01:00"))
      .andExpect(jsonPath("$.weather.maxWind").value(4.5))
      .andExpect(jsonPath("$.weather.precipitation").isEmpty());
  }

  @Test
  void anAdminCanSendAReportByHand() throws Exception {
    when(commuteReportService.send(CommuteLeg.AFTERNOON, CommuteReportKind.MANUAL))
      .thenReturn(new CommuteDelivery(new CommuteMessage("title", "text"), true));

    mockMvc.perform(post("/api/admin/commute/send").param("leg", "AFTERNOON").with(admin()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.sent").value(true))
      .andExpect(jsonPath("$.title").value("title"))
      .andExpect(jsonPath("$.text").value("text"));
  }

  @Test
  void nobodyElseCanSendOne() throws Exception {
    mockMvc.perform(post("/api/admin/commute/send").param("leg", "MORNING").with(oauth2Login()))
      .andExpect(status().isForbidden());
    mockMvc.perform(post("/api/admin/commute/send").param("leg", "MORNING"))
      .andExpect(status().isUnauthorized());
    verifyNoInteractions(commuteReportService);
  }

  @Test
  void onlyAnAdminCanSendTheOfficeDays() throws Exception {
    when(officeWeekService.sendComingWeek()).thenReturn(new CommuteDelivery(new CommuteMessage("title", "text"), false));

    mockMvc.perform(post("/api/admin/commute/office-days/send").with(oauth2Login()))
      .andExpect(status().isForbidden());
    mockMvc.perform(post("/api/admin/commute/office-days/send"))
      .andExpect(status().isUnauthorized());
    verifyNoInteractions(officeWeekService);

    mockMvc.perform(post("/api/admin/commute/office-days/send").with(admin()))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.sent").value(false))
      .andExpect(jsonPath("$.title").value("title"));
  }

  @Test
  void anUnknownLegIsABadRequest() throws Exception {
    mockMvc.perform(get("/api/admin/commute").param("leg", "NIGHT").with(admin()))
      .andExpect(status().isBadRequest());
  }

  @Test
  void anOrdinaryUserIsRefused() throws Exception {
    mockMvc.perform(get("/api/admin/commute").param("leg", "MORNING").with(oauth2Login()))
      .andExpect(status().isForbidden());
  }
}
