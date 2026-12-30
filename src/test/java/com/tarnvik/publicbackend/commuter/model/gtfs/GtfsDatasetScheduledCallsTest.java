package com.tarnvik.publicbackend.commuter.model.gtfs;

import com.tarnvik.publicbackend.commuter.CommuteFixtures.Call;
import com.tarnvik.publicbackend.commuter.model.domain.entity.TransportMode;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.GroupKey;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.tarnvik.publicbackend.commuter.CommuteFixtures.SERVICE;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.dataset;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.route;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;

class GtfsDatasetScheduledCallsTest {
  private static final LocalDate DATE = LocalDate.of(2026, 9, 1);
  private static final Instant TWELVE = Instant.parse("2026-09-01T10:00:00Z");
  private static final Instant THIRTEEN = Instant.parse("2026-09-01T11:00:00Z");
  private static final GroupKey TRAINS = new GroupKey(TransportMode.TRAIN, 1);
  private static final GtfsRouteInfo TRAIN = route(TransportMode.TRAIN, 1, "43");

  private static List<String> find(LocalDate date, GtfsTripInfo... trips) {
    return dataset(DATE, List.of(trips)).findScheduledCalls(TRAINS, "A", "B", date, TWELVE, THIRTEEN).stream()
      .map(call -> call.trip().getTripId())
      .toList();
  }

  @Test
  void findsTripsInDepartureOrderWithTheirInstant() {
    GtfsTripInfo later = trip("later", TRAIN, SERVICE, new Call("A", "12:40:00"), new Call("B", "12:50:00"));
    GtfsTripInfo sooner = trip("sooner", TRAIN, SERVICE, new Call("X", "12:00:00"), new Call("A", "12:10:00"),
      new Call("B", "12:20:00"));

    List<ScheduledCall> calls = dataset(DATE, List.of(later, sooner))
      .findScheduledCalls(TRAINS, "A", "B", DATE, TWELVE, THIRTEEN);

    assertThat(calls).extracting(call -> call.trip().getTripId()).containsExactly("sooner", "later");
    assertThat(calls.getFirst().departure()).isEqualTo(Instant.parse("2026-09-01T10:10:00Z"));
    assertThat(calls.getFirst().stopTime().getStopSequence()).isEqualTo(2);
  }

  @Test
  void leavesOutTheOtherDirectionAndTripsNotCallingAtBoth() {
    assertThat(find(DATE,
      trip("opposite", TRAIN, SERVICE, new Call("B", "12:10:00"), new Call("A", "12:20:00")),
      trip("short", TRAIN, SERVICE, new Call("A", "12:10:00"), new Call("X", "12:20:00")))).isEmpty();
  }

  @Test
  void leavesOutOtherServicesDaysTimesAndGroups() {
    GtfsTripInfo wanted = trip("wanted", TRAIN, SERVICE, new Call("A", "12:10:00"), new Call("B", "12:20:00"));

    assertThat(find(DATE, wanted,
      trip("sunday", TRAIN, "sunday", new Call("A", "12:10:00"), new Call("B", "12:20:00")),
      trip("early", TRAIN, SERVICE, new Call("A", "11:59:00"), new Call("B", "12:20:00")),
      trip("bus", route(TransportMode.BUS, 1, "112"), SERVICE, new Call("A", "12:10:00"), new Call("B", "12:20:00"))))
      .containsExactly("wanted");
    assertThat(find(DATE.plusDays(1), wanted)).isEmpty();
  }
}
