package com.tarnvik.publicbackend.commuter.model.commute;

import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.DelaySource;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.time.Duration;
import java.time.Instant;

/** One scheduled trip at the boarding stop, matched against what the realtime feeds say about it. */
@Value
@Builder
@Jacksonized
public class CommuteTrip {
  String tripId;
  String line;
  String destination;
  CommuteTripStatus status;

  /** When the timetable says it leaves the boarding stop. */
  Instant scheduled;

  /**
   * When it left, or is expected to leave, the boarding stop. This is the plain timetable whenever the delay
   * is unknown. Null when it is missing or cancelled.
   */
  Instant expected;

  /** <b>Null means unknown</b>, which is not the same as on time. */
  Duration delay;

  /** Null exactly when the delay is. */
  DelaySource delaySource;

  /** Whether a vehicle is actually running this trip, which is the only firm evidence of traffic there is. */
  public boolean isObserved() {
    return status == CommuteTripStatus.PASSED || status == CommuteTripStatus.ON_ITS_WAY;
  }
}
