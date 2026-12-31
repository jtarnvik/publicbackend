package com.tarnvik.publicbackend.commuter.port.outgoing.rest.smhi;

import com.sun.net.httpserver.HttpServer;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.commute.WeatherHour;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Against a local server rather than a mock, since the timeout is part of what is tested. */
class SmhiProviderTest {
  /** Cut down from a real answer, with some values replaced by the ones SMHI uses for missing. */
  private static final String FORECAST = """
    {"createdTime": "2026-12-31T08:18:15Z", "timeSeries": [
      {"time": "2026-12-31T09:00:00Z", "intervalParametersStartTime": "2026-12-31T08:00:00Z", "data": {
        "air_temperature": 3.9, "wind_speed": 2.5, "wind_speed_of_gust": 5.0, "precipitation_amount_mean": 0.3,
        "probability_of_precipitation": 87, "precipitation_frozen_part": 0, "symbol_code": 18}},
      {"time": "2026-12-31T10:00:00Z", "intervalParametersStartTime": "2026-12-31T09:00:00Z", "data": {
        "air_temperature": 9999, "wind_speed": 2.4, "precipitation_amount_mean": 0.0,
        "probability_of_precipitation": 0, "precipitation_frozen_part": -9}}]}
    """;

  private HttpServer server;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private void answerWith(int status, String body) {
    server.createContext("/api/category/snow1g/version/1/geotype/point/", exchange -> {
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, bytes.length);
      exchange.getResponseBody().write(bytes);
      exchange.close();
    });
  }

  private SmhiProvider provider(Duration timeout) {
    String baseUrl = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
    return new SmhiProvider(baseUrl, timeout);
  }

  @Test
  void theHoursAreReadAndMissingValuesAreNull() {
    answerWith(200, FORECAST);

    List<WeatherHour> hours = provider(Duration.ofSeconds(5)).fetchForecast();

    assertThat(hours).containsExactly(
      WeatherHour.builder()
        .window(new CommuteWindow(Instant.parse("2026-12-31T08:00:00Z"), Instant.parse("2026-12-31T09:00:00Z")))
        .temperature(3.9).wind(2.5).gust(5.0).precipitation(0.3).precipitationProbability(87.0).frozenPart(0.0).build(),
      WeatherHour.builder()
        .window(new CommuteWindow(Instant.parse("2026-12-31T09:00:00Z"), Instant.parse("2026-12-31T10:00:00Z")))
        .wind(2.4).precipitation(0.0).precipitationProbability(0.0).build());
  }

  @Test
  void anErrorOrAnUnknownFormatGivesNoForecast() {
    answerWith(500, "");
    assertThat(provider(Duration.ofSeconds(5)).fetchForecast()).isEmpty();

    server.removeContext("/api/category/snow1g/version/1/geotype/point/");
    answerWith(200, "{\"timeSeries\": [{\"validTime\": \"2026-12-31T09:00:00Z\"}]}");
    assertThat(provider(Duration.ofSeconds(5)).fetchForecast()).isEmpty();
  }

  @Test
  void aServerThatNeverAnswersIsGivenUpOn() {
    server.createContext("/api/", exchange -> {});

    long start = System.nanoTime();

    assertThat(provider(Duration.ofMillis(300)).fetchForecast()).isEmpty();
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
  }
}
