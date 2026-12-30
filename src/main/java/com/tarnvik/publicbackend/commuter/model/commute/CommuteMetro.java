package com.tarnvik.publicbackend.commuter.model.commute;

import java.time.Duration;

/**
 * The metro in the travelling direction, for information only: it never affects the verdict.
 *
 * @param vehicles    trains on the stretch the live view covers
 * @param measured    how many of them have a delay measured by SL
 * @param medianDelay over the measured ones, null when there are none
 */
public record CommuteMetro(int vehicles, int measured, Duration medianDelay) {}
