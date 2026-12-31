package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class CommuteReportResponse {
  String leg;
  /** Local time, {@code HH:mm:ss}. */
  String createdAt;
  String verdict;
  /** Null on a leg without a bus. */
  CommuteAssessmentResponse bus;
  CommuteAssessmentResponse train;
  /** For information only, never part of the verdict. */
  CommuteMetroResponse metro;
  /** For information only. Null in the morning, and when there is no forecast. */
  CommuteWeatherResponse weather;
  boolean cancellationsKnown;
}
