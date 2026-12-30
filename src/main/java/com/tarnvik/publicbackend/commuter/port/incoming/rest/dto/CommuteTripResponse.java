package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

import lombok.Builder;
import lombok.Value;

/** One trip at the boarding stop. Times are local, {@code HH:mm:ss}. */
@Value
@Builder
public class CommuteTripResponse {
  String tripId;
  String line;
  String destination;
  String status;
  String scheduled;
  /** Null when the trip is missing or cancelled. */
  String expected;
  /** Null means unknown, not on time. */
  Integer delaySeconds;
  String delaySource;
}
