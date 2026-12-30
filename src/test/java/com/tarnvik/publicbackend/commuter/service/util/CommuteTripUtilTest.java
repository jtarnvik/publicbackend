package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.CommuteFixtures.Call;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTripStatus;
import com.tarnvik.publicbackend.commuter.model.domain.entity.TransportMode;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdate;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdate.StopDelay;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdates;
import com.tarnvik.publicbackend.commuter.model.gtfs.ScheduledCall;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.DelaySource;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.LiveVehicle;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.StopPrediction;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.tarnvik.publicbackend.commuter.CommuteFixtures.SERVICE;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.route;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;

/** One trip, boarded at its third stop: Start 12:00, Before 12:10, Board 12:20, End 12:40. */
class CommuteTripUtilTest {
  private static final GtfsTripInfo TRIP = trip("t1", route(TransportMode.TRAIN, 1, "43"), SERVICE,
    new Call("Start", "12:00:00"), new Call("Before", "12:10:00"), new Call("Board", "12:20:00"),
    new Call("End", "12:40:00"));
  private static final ScheduledCall CALL = new ScheduledCall(TRIP, TRIP.getStopTimes().get(2), at(20));
  private static final GtfsTripUpdates NO_UPDATES = new GtfsTripUpdates(Map.of(), Set.of(), true);

  private static Instant at(int minute) {
    return Instant.parse("2026-09-01T10:00:00Z").plus(Duration.ofMinutes(minute));
  }

  private static CommuteTrip match(List<LiveVehicle> vehicles, GtfsTripUpdates updates, int now) {
    return CommuteTripUtil.match(List.of(CALL), vehicles, updates, at(now)).getFirst();
  }

  private static LiveVehicle vehicle(Integer delayMinutes, StopPrediction... ahead) {
    return LiveVehicle.builder()
      .trip(TRIP)
      .delay(delayMinutes == null ? null : Duration.ofMinutes(delayMinutes))
      .delaySource(delayMinutes == null ? null : DelaySource.GEOMETRY)
      .stopPredictions(List.of(ahead))
      .build();
  }

  @Test
  void aTripWithoutAVehicleGoesFromNotStartedThroughMissingToEnded() {
    assertThat(match(List.of(), NO_UPDATES, -1).getStatus()).isEqualTo(CommuteTripStatus.NOT_STARTED);
    assertThat(match(List.of(), NO_UPDATES, 4).getStatus()).isEqualTo(CommuteTripStatus.NOT_STARTED);
    assertThat(match(List.of(), NO_UPDATES, 5).getStatus()).isEqualTo(CommuteTripStatus.MISSING);
    assertThat(match(List.of(), NO_UPDATES, 5).getExpected()).isNull();
    assertThat(match(List.of(), NO_UPDATES, 41).getStatus()).isEqualTo(CommuteTripStatus.ENDED);
  }

  @Test
  void aCancelledTripIsCancelledEvenBeforeItStarts() {
    GtfsTripUpdates updates = new GtfsTripUpdates(Map.of(), Set.of("t1"), true);

    CommuteTrip trip = match(List.of(), updates, -30);

    assertThat(trip.getStatus()).isEqualTo(CommuteTripStatus.CANCELLED);
    assertThat(trip.getExpected()).isNull();
  }

  @Test
  void aVehicleWaitingAtItsOriginHasNotStartedAndIsNotEarly() {
    LiveVehicle waiting = vehicle(-9, new StopPrediction("Before", at(1)), new StopPrediction("Board", at(11)));

    CommuteTrip trip = match(List.of(waiting), NO_UPDATES, -5);

    assertThat(trip.getStatus()).isEqualTo(CommuteTripStatus.NOT_STARTED);
    assertThat(trip.getExpected()).isEqualTo(at(20));
    assertThat(trip.getDelay()).isNull();
  }

  @Test
  void aMovingVehicleKeepsItsReportedDelay() {
    LiveVehicle moving = vehicle(3, new StopPrediction("Before", at(13)), new StopPrediction("Board", at(23)));

    CommuteTrip trip = match(List.of(moving), NO_UPDATES, 8);

    assertThat(trip.getStatus()).isEqualTo(CommuteTripStatus.ON_ITS_WAY);
    assertThat(trip.getDelay()).isEqualTo(Duration.ofMinutes(3));
    assertThat(trip.getExpected()).isEqualTo(at(23));
  }

  @Test
  void aStuckVehicleIsAsLateAsItIsOverdue() {
    // The delay froze at one minute, but it should have left its next stop nineteen minutes ago.
    LiveVehicle stuck = vehicle(1, new StopPrediction("Before", at(11)), new StopPrediction("Board", at(21)));

    CommuteTrip trip = match(List.of(stuck), NO_UPDATES, 30);

    assertThat(trip.getDelay()).isEqualTo(Duration.ofMinutes(20));
    assertThat(trip.getExpected()).isEqualTo(at(40));
  }

  @Test
  void anUnknownDelayStaysUnknownUntilTheVehicleIsOverdue() {
    LiveVehicle unmeasured = vehicle(null, new StopPrediction("Before", at(10)), new StopPrediction("Board", at(20)));

    assertThat(match(List.of(unmeasured), NO_UPDATES, 8).getDelay()).isNull();
    assertThat(match(List.of(unmeasured), NO_UPDATES, 17).getDelay()).isEqualTo(Duration.ofMinutes(7));
  }

  @Test
  void aVehiclePastTheStopUsesTheDelayMeasuredThere() {
    LiveVehicle past = vehicle(9, new StopPrediction("End", at(49)));
    GtfsTripUpdate update = new GtfsTripUpdate("t1",
      List.of(new StopDelay(1, 0), new StopDelay(3, 120), new StopDelay(4, 0)));

    CommuteTrip measured = match(List.of(past), new GtfsTripUpdates(Map.of("t1", update), Set.of(), true), 30);
    CommuteTrip fallback = match(List.of(past), NO_UPDATES, 30);

    assertThat(measured.getStatus()).isEqualTo(CommuteTripStatus.PASSED);
    assertThat(measured.getDelay()).isEqualTo(Duration.ofMinutes(2));
    assertThat(measured.getDelaySource()).isEqualTo(DelaySource.TRIP_UPDATES);
    assertThat(fallback.getDelay()).isEqualTo(Duration.ofMinutes(9));
  }

  @Test
  void aVehicleThatCannotBePlacedHasAnUnknownDelay() {
    CommuteTrip trip = match(List.of(vehicle(null)), NO_UPDATES, 10);

    assertThat(trip.getStatus()).isEqualTo(CommuteTripStatus.ON_ITS_WAY);
    assertThat(trip.getDelay()).isNull();
  }
}
