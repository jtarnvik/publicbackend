package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

import lombok.Builder;
import lombok.Value;

/** Null values are unknown. Temperatures in °C, wind in m/s, precipitation in mm of water. */
@Value
@Builder
public class CommuteWeatherResponse {
  CommuteWindowResponse window;
  Double minTemperature;
  Double maxTemperature;
  Double maxWind;
  Double maxGust;
  Double precipitation;
  Double precipitationProbability;
  boolean snow;
}
