package com.tarnvik.publicbackend.commuter.model.commute;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;

@Value
@Builder
@Jacksonized
public class CommuteReport {
  CommuteLeg leg;
  Instant createdAt;

  /** The worst of the bus and the train. */
  CommuteVerdict verdict;

  /** Null on a leg without a bus. */
  CommuteAssessment bus;

  CommuteAssessment train;

  CommuteMetro metro;

  /** For the walk home, for information only. Null in the morning, and when there is no forecast. */
  CommuteWeather weather;

  /** False when the feed that carries cancellations was down, so a cancelled trip can look like a normal one. */
  boolean cancellationsKnown;
}
