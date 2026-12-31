package com.tarnvik.publicbackend.commuter.port.outgoing.rest.smhi;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.commute.WeatherHour;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Weather forecasts from SMHI's open data, which is free and needs no key. */
@Slf4j
@Component
public class SmhiProvider {
  private static final String BASE_URL = "https://opendata-download-metfcst.smhi.se";

  /** Sundbyberg station. The forecast's grid is some kilometres wide, so more decimals would add nothing. */
  private static final String FORECAST_PATH =
    "/api/category/snow1g/version/1/geotype/point/lon/17.97/lat/59.36/data.json";

  /** For connecting and for the answer, each. The report is worth more on time than with the weather in it. */
  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  /** What SMHI sends for a value it does not have. */
  private static final double MISSING = 9999;

  private final RestClient restClient;

  @Autowired
  public SmhiProvider() {
    this(BASE_URL, TIMEOUT);
  }

  SmhiProvider(String baseUrl, Duration timeout) {
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(timeout);
    this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
  }

  /** @return the hours ahead at Sundbyberg, or an empty list when SMHI has no usable answer */
  public List<WeatherHour> fetchForecast() {
    try {
      JsonNode forecast = restClient.get().uri(FORECAST_PATH).retrieve().requiredBody(JsonNode.class);
      List<WeatherHour> hours = new ArrayList<>();
      for (JsonNode hour : forecast.path("timeSeries")) {
        hours.add(toWeatherHour(hour));
      }
      if (hours.isEmpty()) {
        log.error("The SMHI forecast has no hours in it");
      }
      return hours;
    } catch (Exception e) {
      log.error("Failed to fetch the SMHI forecast: {}", e.getMessage());
      return List.of();
    }
  }

  private static WeatherHour toWeatherHour(JsonNode hour) {
    JsonNode data = hour.path("data");
    Double frozenPart = number(data, "precipitation_frozen_part");
    return WeatherHour.builder()
      .window(new CommuteWindow(Instant.parse(hour.path("intervalParametersStartTime").asString()),
        Instant.parse(hour.path("time").asString())))
      .temperature(number(data, "air_temperature"))
      .wind(number(data, "wind_speed"))
      .gust(number(data, "wind_speed_of_gust"))
      .precipitation(number(data, "precipitation_amount_mean"))
      .precipitationProbability(number(data, "probability_of_precipitation"))
      // Negative when there is no precipitation to be frozen.
      .frozenPart(frozenPart == null || frozenPart < 0 ? null : frozenPart)
      .build();
  }

  private static Double number(JsonNode data, String name) {
    JsonNode value = data.path(name);
    return value.isNumber() && value.asDouble() != MISSING ? value.asDouble() : null;
  }
}
