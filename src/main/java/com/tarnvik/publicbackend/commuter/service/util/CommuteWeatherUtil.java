package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteWeather;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.commute.WeatherHour;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/** Sums up an hourly forecast for the time of the walk. */
public class CommuteWeatherUtil {
  private static final double PERCENT = 100;

  private CommuteWeatherUtil() {}

  /** @return null when the forecast says nothing about the walk */
  public static CommuteWeather summarise(List<WeatherHour> forecast, CommuteWindow walk) {
    List<WeatherHour> hours = forecast.stream()
      .filter(hour -> hour.getWindow().from().isBefore(walk.to()) && hour.getWindow().to().isAfter(walk.from()))
      .toList();
    if (hours.isEmpty()) {
      return null;
    }
    Double precipitation = totalPrecipitation(hours);
    return CommuteWeather.builder()
      .window(walk)
      .minTemperature(known(hours, WeatherHour::getTemperature).min(Double::compare).orElse(null))
      .maxTemperature(max(hours, WeatherHour::getTemperature))
      .maxWind(max(hours, WeatherHour::getWind))
      .maxGust(max(hours, WeatherHour::getGust))
      .precipitation(precipitation)
      .precipitationProbability(max(hours, WeatherHour::getPrecipitationProbability))
      .snow(precipitation != null && frozenPrecipitation(hours) > precipitation / 2)
      .build();
  }

  /** Null as soon as one hour is missing, since the sum of the others would look like a drier walk than it is. */
  private static Double totalPrecipitation(List<WeatherHour> hours) {
    if (hours.stream().anyMatch(hour -> hour.getPrecipitation() == null)) {
      return null;
    }
    return hours.stream().mapToDouble(WeatherHour::getPrecipitation).sum();
  }

  private static double frozenPrecipitation(List<WeatherHour> hours) {
    return hours.stream()
      .filter(hour -> hour.getFrozenPart() != null)
      .mapToDouble(hour -> hour.getPrecipitation() * hour.getFrozenPart() / PERCENT)
      .sum();
  }

  private static Double max(List<WeatherHour> hours, Function<WeatherHour, Double> value) {
    return known(hours, value).max(Double::compare).orElse(null);
  }

  private static Stream<Double> known(List<WeatherHour> hours, Function<WeatherHour, Double> value) {
    return hours.stream().map(value).filter(Objects::nonNull);
  }
}
