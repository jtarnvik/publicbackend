package com.tarnvik.publicbackend.commuter.model.commute;

import java.time.Instant;

/** A stretch of time at the boarding stop. */
public record CommuteWindow(Instant from, Instant to) {}
