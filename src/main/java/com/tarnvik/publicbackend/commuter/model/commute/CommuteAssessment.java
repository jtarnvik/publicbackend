package com.tarnvik.publicbackend.commuter.model.commute;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.util.List;
import java.util.Map;

/** The verdict on one part of the trip, with every number it was based on. */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class CommuteAssessment {
  CommuteVerdict verdict;

  /** In Swedish and written to be read by the traveller, since they go into the message as they are. */
  List<String> reasons;

  /** When the traveller boards. */
  CommuteWindow travelWindow;

  /** Trips per status. Statuses no trip has are left out. */
  @Builder.Default
  Map<CommuteTripStatus, Long> tripCounts = Map.of();

  /** Trips with a vehicle whose delay could not be measured. */
  long unknownDelays;

  /** Only for trains. */
  @Builder.Default
  List<CommuteGap> gaps = List.of();

  @Builder.Default
  List<CommuteTrip> trips = List.of();

  public static CommuteAssessment unknown(String reason) {
    return CommuteAssessment.builder().verdict(CommuteVerdict.UNKNOWN).reasons(List.of(reason)).build();
  }
}
