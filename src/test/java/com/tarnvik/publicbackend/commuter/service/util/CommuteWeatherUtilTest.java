package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteWeather;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.commute.WeatherHour;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CommuteWeatherUtilTest {
  private static final Instant START = Instant.parse("2026-09-01T14:00:00Z");
  private static final CommuteWindow WALK = new CommuteWindow(START, START.plus(Duration.ofMinutes(90)));

  /** An hour starting this many hours after the walk does. */
  private static WeatherHour.WeatherHourBuilder hour(int offset, double value) {
    Instant from = START.plus(Duration.ofHours(offset));
    return WeatherHour.builder().window(new CommuteWindow(from, from.plus(Duration.ofHours(1))))
      .temperature(value).wind(value).gust(value).precipitation(value).precipitationProbability(value);
  }

  @Test
  void onlyTheHoursTheWalkTouchesCount() {
    CommuteWeather weather = CommuteWeatherUtil.summarise(
      List.of(hour(-1, 50).build(), hour(0, 3).build(), hour(1, 5).build(), hour(2, 50).build()), WALK);

    assertThat(weather.getWindow()).isEqualTo(WALK);
    assertThat(weather.getMinTemperature()).isEqualTo(3);
    assertThat(weather.getMaxTemperature()).isEqualTo(5);
    assertThat(weather.getMaxWind()).isEqualTo(5);
    assertThat(weather.getMaxGust()).isEqualTo(5);
    assertThat(weather.getPrecipitation()).isEqualTo(8);
    assertThat(weather.getPrecipitationProbability()).isEqualTo(5);
  }

  @Test
  void aForecastThatDoesNotCoverTheWalkGivesNothing() {
    assertThat(CommuteWeatherUtil.summarise(List.of(), WALK)).isNull();
    assertThat(CommuteWeatherUtil.summarise(List.of(hour(2, 1).build()), WALK)).isNull();
  }

  @Test
  void aMissingHourOfPrecipitationMakesTheTotalUnknown() {
    CommuteWeather weather = CommuteWeatherUtil.summarise(
      List.of(hour(0, 3).precipitation(null).temperature(null).frozenPart(100.0).build(), hour(1, 5).build()), WALK);

    assertThat(weather.getPrecipitation()).isNull();
    assertThat(weather.isSnow()).isFalse();
    assertThat(weather.getMinTemperature()).isEqualTo(5);
  }

  @Test
  void itIsSnowWhenMostOfTheWaterIsFrozen() {
    WeatherHour littleSnow = hour(0, 1).frozenPart(100.0).build();

    assertThat(CommuteWeatherUtil.summarise(List.of(littleSnow, hour(1, 5).frozenPart(0.0).build()), WALK).isSnow())
      .isFalse();
    assertThat(CommuteWeatherUtil.summarise(List.of(littleSnow, hour(1, 5).frozenPart(60.0).build()), WALK).isSnow())
      .isTrue();
    assertThat(CommuteWeatherUtil.summarise(List.of(hour(0, 0).build(), hour(1, 0).build()), WALK).isSnow()).isFalse();
  }
}
