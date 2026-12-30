package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip.CommuteTripBuilder;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTripStatus;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsStopInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsStopTimeInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdate;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdates;
import com.tarnvik.publicbackend.commuter.model.gtfs.ScheduledCall;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.DelaySource;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.LiveVehicle;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.StopPrediction;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.util.GtfsUtil;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Matches the trips the timetable promises against the vehicles that are actually out there. */
public class CommuteTripUtil {
  /** How long after its scheduled start a trip may lack a vehicle before it counts as missing. */
  static final Duration START_GRACE = Duration.ofMinutes(5);

  private CommuteTripUtil() {}

  public static List<CommuteTrip> match(List<ScheduledCall> calls, List<LiveVehicle> vehicles,
                                        GtfsTripUpdates tripUpdates, Instant now) {
    Map<String, LiveVehicle> vehicleByTripId = new HashMap<>();
    for (LiveVehicle vehicle : vehicles) {
      vehicleByTripId.put(vehicle.getTrip().getTripId(), vehicle);
    }
    return calls.stream()
      .map(call -> match(call, vehicleByTripId.get(call.trip().getTripId()), tripUpdates, now))
      .toList();
  }

  private static CommuteTrip match(ScheduledCall call, LiveVehicle vehicle, GtfsTripUpdates tripUpdates,
                                   Instant now) {
    CommuteTripBuilder trip = CommuteTrip.builder()
      .tripId(call.trip().getTripId())
      .line(call.trip().getRouteInfo().getRouteShortName())
      .destination(call.stopTime().getStopHeadsign())
      .scheduled(call.departure());

    if (tripUpdates.cancelledTripIds().contains(call.trip().getTripId())) {
      return trip.status(CommuteTripStatus.CANCELLED).build();
    }
    Instant scheduledStart = scheduledAt(call, call.trip().getStopTimes().getFirst().getDepartureTime());
    if (now.isBefore(scheduledStart)) {
      // Even with a vehicle: one waiting at its origin projects as running minutes early, which it is not.
      return trip.status(CommuteTripStatus.NOT_STARTED).expected(call.departure()).build();
    }
    if (vehicle == null) {
      return withoutVehicle(trip, call, scheduledStart, now);
    }
    return withVehicle(trip, call, vehicle, tripUpdates.measuredByTripId().get(call.trip().getTripId()), now);
  }

  private static CommuteTrip withoutVehicle(CommuteTripBuilder trip, ScheduledCall call, Instant scheduledStart,
                                            Instant now) {
    Instant scheduledEnd = scheduledAt(call, call.trip().getStopTimes().getLast().getArrivalTime());
    if (now.isAfter(scheduledEnd)) {
      return trip.status(CommuteTripStatus.ENDED).expected(call.departure()).build();
    }
    if (now.isBefore(scheduledStart.plus(START_GRACE))) {
      return trip.status(CommuteTripStatus.NOT_STARTED).expected(call.departure()).build();
    }
    return trip.status(CommuteTripStatus.MISSING).build();
  }

  private static CommuteTrip withVehicle(CommuteTripBuilder trip, ScheduledCall call, LiveVehicle vehicle,
                                         GtfsTripUpdate tripUpdate, Instant now) {
    List<StopPrediction> ahead = vehicle.getStopPredictions();
    if (ahead.isEmpty() && vehicle.getDelay() == null) {
      // Running, but nothing could be worked out about where it is. The timetable is the best guess left.
      CommuteTripStatus status = call.departure().isAfter(now) ? CommuteTripStatus.ON_ITS_WAY : CommuteTripStatus.PASSED;
      return trip.status(status).expected(call.departure()).build();
    }
    String boardingStationId = GtfsUtil.getSafeParent(call.stopTime().getStop())
      .map(GtfsStopInfo::getStopId)
      .orElse(null);
    boolean stillAhead = ahead.stream().anyMatch(prediction -> prediction.stopId().equals(boardingStationId));
    if (stillAhead) {
      return onItsWay(trip, call, vehicle, now);
    }
    return passed(trip, call, vehicle, tripUpdate);
  }

  /**
   * A vehicle yet to reach the boarding stop, with the time it is overdue at its <em>next</em> stop added to
   * its delay.
   * <p>
   * The reported delay is frozen for as long as a vehicle stands still, so one stuck in traffic would otherwise
   * keep the delay it had when it stopped. If it was predicted to have left its next stop by now and has not,
   * it is at least that much later than reported. This holds even when no delay could be measured, because the
   * prediction is then the timetable itself.
   */
  private static CommuteTrip onItsWay(CommuteTripBuilder trip, ScheduledCall call, LiveVehicle vehicle, Instant now) {
    Duration overdue = Duration.between(vehicle.getStopPredictions().getFirst().departure(), now);
    if (overdue.isNegative()) {
      overdue = Duration.ZERO;
    }
    trip.status(CommuteTripStatus.ON_ITS_WAY);
    if (vehicle.getDelay() == null && overdue.isZero()) {
      return trip.expected(call.departure()).build();
    }
    Duration delay = vehicle.getDelay() == null ? overdue : vehicle.getDelay().plus(overdue);
    DelaySource source = vehicle.getDelaySource() == null ? DelaySource.GEOMETRY : vehicle.getDelaySource();
    return trip.expected(call.departure().plus(delay)).delay(delay).delaySource(source).build();
  }

  /**
   * A vehicle that has left the boarding stop. How late it was <em>there</em> is what decided the wait, so SL's
   * measurement from that stop is used before the vehicle's current delay.
   */
  private static CommuteTrip passed(CommuteTripBuilder trip, ScheduledCall call, LiveVehicle vehicle,
                                    GtfsTripUpdate tripUpdate) {
    Optional<Duration> measured = Optional.ofNullable(tripUpdate)
      .flatMap(update -> update.delayAtOrBefore(call.stopTime().getStopSequence()));
    Duration delay = measured.orElse(vehicle.getDelay());
    DelaySource source = measured.isPresent() ? DelaySource.TRIP_UPDATES : vehicle.getDelaySource();
    Instant expected = delay == null ? call.departure() : call.departure().plus(delay);
    return trip.status(CommuteTripStatus.PASSED).expected(expected).delay(delay).delaySource(source).build();
  }

  /** Another time of the same trip as an instant, counted from the call whose instant is already known. */
  private static Instant scheduledAt(ScheduledCall call, String gtfsTime) {
    GtfsStopTimeInfo known = call.stopTime();
    int offset = GtfsTimeUtil.toSecondsSinceServiceMidnight(gtfsTime)
      - GtfsTimeUtil.toSecondsSinceServiceMidnight(known.getDepartureTime());
    return call.departure().plusSeconds(offset);
  }
}
