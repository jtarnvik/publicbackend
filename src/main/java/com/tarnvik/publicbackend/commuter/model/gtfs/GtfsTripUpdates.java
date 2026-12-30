package com.tarnvik.publicbackend.commuter.model.gtfs;

import java.util.Map;
import java.util.Set;

/**
 * One fetch of the GTFS-RT TripUpdates feed: what SL has measured, and which trips it has cancelled.
 * <p>
 * The two are kept apart because they answer different questions. A cancelled trip has normally measured
 * nothing, so it would be dropped along with every other trip that has no delay to report.
 *
 * @param measuredByTripId   trips with at least one delay, keyed by trip id
 * @param cancelledTripIds   trips the feed marks as {@code CANCELED}
 * @param available          false when the feed could not be fetched. Both collections are then empty, and an
 *                           empty {@code cancelledTripIds} means "unknown" rather than "nothing is cancelled"
 */
public record GtfsTripUpdates(Map<String, GtfsTripUpdate> measuredByTripId, Set<String> cancelledTripIds,
                              boolean available) {
  public static GtfsTripUpdates unavailable() {
    return new GtfsTripUpdates(Map.of(), Set.of(), false);
  }
}
