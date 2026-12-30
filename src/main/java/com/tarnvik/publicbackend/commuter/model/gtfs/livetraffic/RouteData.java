package com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic;

import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdates;
import lombok.Builder;
import lombok.Value;

import java.time.Instant;
import java.util.List;

/**
 * The live picture of one route group: the stop chain, and every vehicle currently running on it.
 * <p>
 * The chain is held once here rather than on each vehicle — every vehicle in {@code vehicles} was located
 * against this exact {@code liveTrip}, and their {@code segIdx} values index into its stops.
 * <p>
 * When the view is focused the chain is a <em>cropped copy</em> of the group's canonical chain and vehicle
 * indices are rebased onto it, so {@code segIdx} always indexes what is actually being sent. Vehicles
 * outside the window are not in the list; {@code focus} says how many are approaching from each end.
 * <p>
 * This is the internal result of
 * {@link com.tarnvik.publicbackend.commuter.service.GtfsRealtimeService#getRouteData}. It carries the full
 * domain objects; the REST layer maps it down to
 * {@link com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.RouteDataResponse} and sends only what
 * the view needs.
 */
@Value
@Builder
public class RouteData {
  public static final String STATUS_OK = "OK";

  /** {@code "OK"}, or a short description of why the data could not be produced. */
  String status;

  /** The stop chain, cropped when focused. Null when the data could not be produced. */
  LiveTrip liveTrip;

  /** The located vehicles, empty when none are running or no static data is loaded. */
  List<LiveVehicle> vehicles;

  /** How the chain terminates and what is approaching beyond it. Null when the view is not focused. */
  RouteFocus focus;

  /**
   * The trip updates the vehicles' delays were taken from, for every trip in the feed and not only this
   * group's. Internal only, never sent to the live view. Marked unavailable when the data could not be
   * produced.
   */
  @Builder.Default
  GtfsTripUpdates tripUpdates = GtfsTripUpdates.unavailable();

  /**
   * When the realtime feeds were fetched. The poll loop keeps its previous value when a cycle fails, so data
   * can be old without anything else here saying so. Null when the data could not be produced.
   */
  Instant fetchedAt;

  public boolean isOk() {
    return STATUS_OK.equals(status);
  }
}
