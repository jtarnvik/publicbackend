package com.tarnvik.publicbackend.commuter.model.commute;

/** What has become of one scheduled trip, seen from the stop where the traveller boards. */
public enum CommuteTripStatus {
  /** Has a vehicle, which has already left the stop. */
  PASSED,
  /** Has a vehicle, which has yet to reach the stop. */
  ON_ITS_WAY,
  /** Not due to set out yet, so all that is known is the timetable. */
  NOT_STARTED,
  /** Should be on the road now, but no vehicle is reporting. */
  MISSING,
  CANCELLED,
  /**
   * Should have reached its terminus by now and has no vehicle. That is how a normal trip ends, and also how
   * one that never ran looks, so it is evidence of neither.
   */
  ENDED
}
