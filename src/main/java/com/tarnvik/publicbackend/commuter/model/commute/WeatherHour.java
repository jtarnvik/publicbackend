package com.tarnvik.publicbackend.commuter.model.commute;

import lombok.Builder;
import lombok.Value;

/** The forecast for one stretch of time, normally an hour. Every value is null when the forecast lacks it. */
@Value
@Builder
public class WeatherHour {
  CommuteWindow window;

  /** At the end of the window, in °C, as is the wind. */
  Double temperature;

  /** In m/s. */
  Double wind;
  Double gust;

  /** During the window, in mm of water. */
  Double precipitation;

  /** In percent. */
  Double precipitationProbability;

  /** How much of the precipitation is frozen, in percent. Null when there is none, too. */
  Double frozenPart;
}
