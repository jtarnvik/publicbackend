package com.tarnvik.publicbackend.commuter;

import com.tarnvik.publicbackend.commuter.model.domain.entity.GtfsMonitoredRoute;
import com.tarnvik.publicbackend.commuter.model.domain.entity.TransportMode;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsDataset;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsRouteInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsStopInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsStopTimeInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripInfo;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A small hand-made timetable for the commute tests. */
public class CommuteFixtures {
  public static final String SERVICE = "weekday";

  private CommuteFixtures() {}

  /** A call at a parent station at a GTFS time. */
  public record Call(String stationId, String time) {}

  public static GtfsRouteInfo route(TransportMode mode, int routeGroup, String line) {
    GtfsMonitoredRoute monitoredRoute = new GtfsMonitoredRoute();
    monitoredRoute.setTransportMode(mode);
    monitoredRoute.setRouteGroup(routeGroup);
    monitoredRoute.setRouteShortName(line);
    return new GtfsRouteInfo(mode + line, line, line, mode.getGtfsRouteType(), monitoredRoute);
  }

  public static GtfsTripInfo trip(String tripId, GtfsRouteInfo route, String serviceId, Call... calls) {
    List<GtfsStopTimeInfo> stopTimes = new ArrayList<>();
    for (Call call : calls) {
      GtfsStopInfo parent = GtfsStopInfo.builder().stopId(call.stationId()).stopName(call.stationId()).build();
      GtfsStopInfo platform = GtfsStopInfo.builder()
        .stopId("platform-" + call.stationId()).stopName(call.stationId()).parentStation(parent).build();
      stopTimes.add(GtfsStopTimeInfo.builder()
        .stopSequence(stopTimes.size() + 1).stop(platform).arrivalTime(call.time()).departureTime(call.time())
        .stopHeadsign("Terminus").build());
    }
    return GtfsTripInfo.builder()
      .tripId(tripId).routeInfo(route).serviceId(serviceId).stopTimes(stopTimes).build();
  }

  public static GtfsDataset dataset(LocalDate date, List<GtfsTripInfo> trips) {
    Map<String, GtfsTripInfo> tripsById = new HashMap<>();
    trips.forEach(trip -> tripsById.put(trip.getTripId(), trip));
    return new GtfsDataset(List.of(), Map.of(), tripsById, Map.of(), Map.of(), Map.of(date, Set.of(SERVICE)));
  }
}
