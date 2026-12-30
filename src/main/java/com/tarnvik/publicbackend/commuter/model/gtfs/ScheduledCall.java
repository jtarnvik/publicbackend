package com.tarnvik.publicbackend.commuter.model.gtfs;

import java.time.Instant;

/**
 * One scheduled trip calling at one stop on one particular day.
 *
 * @param stopTime  the trip's call at the stop that was asked about
 * @param departure when the timetable says it leaves that stop
 */
public record ScheduledCall(GtfsTripInfo trip, GtfsStopTimeInfo stopTime, Instant departure) {}
