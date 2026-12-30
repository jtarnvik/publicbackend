package com.tarnvik.publicbackend.commuter.model.commute;

import java.time.Duration;

/** The longest wait between two departures somewhere in a window: as timetabled, and as it is turning out. */
public record CommuteGap(CommuteWindow window, Duration timetabled, Duration expected) {
  public Duration excess() {
    return expected.minus(timetabled);
  }
}
