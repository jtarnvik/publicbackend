package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Map;

@Value
@Builder
public class CommuteAssessmentResponse {
  String verdict;
  List<String> reasons;
  /** The configured boarding times. */
  CommuteWindowResponse travelWindow;
  Map<String, Long> tripCounts;
  long unknownDelays;
  List<CommuteGapResponse> gaps;
  List<CommuteTripResponse> trips;
}
