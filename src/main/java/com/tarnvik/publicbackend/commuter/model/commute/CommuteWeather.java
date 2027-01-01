package com.tarnvik.publicbackend.commuter.model.commute;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/** The forecast for the walk home, for information only. Any value but the window can be null, meaning unknown. */
@Value
@Builder
@Jacksonized
public class CommuteWeather {
  /** When the walk takes place. */
  CommuteWindow window;

  /** In °C. */
  Double minTemperature;
  Double maxTemperature;

  /** The strongest, in m/s. */
  Double maxWind;
  Double maxGust;

  /** The total for every hour the walk touches, in mm of water. */
  Double precipitation;

  /** For the hour when it is most likely, in percent. */
  Double precipitationProbability;

  /** Whether most of the precipitation is frozen. */
  boolean snow;
}
