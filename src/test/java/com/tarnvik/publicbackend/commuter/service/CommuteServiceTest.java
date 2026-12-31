package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.CommuteFixtures.Call;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTripStatus;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.commute.WeatherHour;
import com.tarnvik.publicbackend.commuter.model.domain.entity.TransportMode;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsRouteInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdates;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.DelaySource;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.LiveVehicle;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.RouteData;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.StopPrediction;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.smhi.SmhiProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.tarnvik.publicbackend.commuter.CommuteFixtures.SERVICE;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.dataset;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.route;
import static com.tarnvik.publicbackend.commuter.CommuteFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Both lines run every ten minutes from 06:00 to 10:00, start ten minutes before the boarding stop and carry on
 * for an hour after it. The report is made at 07:30 for boarding around 08:00.
 */
class CommuteServiceTest {
  private static final LocalDate DATE = LocalDate.of(2026, 9, 1);
  private static final Instant NOW = Instant.parse("2026-09-01T05:30:00Z");
  private static final GtfsRouteInfo TRAIN = route(TransportMode.TRAIN, 1, "43");
  private static final GtfsRouteInfo BUS = route(TransportMode.BUS, 2, "117");
  private static final GtfsRouteInfo METRO = route(TransportMode.METRO, 1, "19");
  private static final String TRAIN_FROM = "9021001006041000";
  private static final String TRAIN_TO = "9021001005320000";
  private static final String BUS_FROM = "9021001012273000";
  private static final String BUS_TO = "9021001012138000";

  private final GtfsAccessService gtfsAccessService = mock(GtfsAccessService.class);
  private final GtfsRealtimeService gtfsRealtimeService = mock(GtfsRealtimeService.class);
  private final SmhiProvider smhiProvider = mock(SmhiProvider.class);
  private final CommuteService service = service("08:00-08:30");
  private final List<GtfsTripInfo> trains = timetable("train", TRAIN, TRAIN_FROM, TRAIN_TO);
  private final List<GtfsTripInfo> buses = timetable("bus", BUS, BUS_FROM, BUS_TO);

  private CommuteService service(String window) {
    return new CommuteService(gtfsAccessService, gtfsRealtimeService, smhiProvider, window, window, window, window);
  }

  private static List<GtfsTripInfo> timetable(String prefix, GtfsRouteInfo route, String from, String to) {
    List<GtfsTripInfo> trips = new ArrayList<>();
    for (int minute = 6 * 60; minute <= 10 * 60; minute += 10) {
      trips.add(trip(prefix + time(minute), route, SERVICE, new Call("Start", time(minute - 10)),
        new Call(from, time(minute)), new Call(to, time(minute + 15)), new Call("End", time(minute + 60))));
    }
    return trips;
  }

  private static String time(int minute) {
    return "%02d:%02d:00".formatted(minute / 60, minute % 60);
  }

  /** Every trip on the road at 07:30, punctual, and predicted to call next at its terminus. */
  private static List<LiveVehicle> punctual(List<GtfsTripInfo> trips) {
    Instant end = NOW.plus(Duration.ofMinutes(30));
    return trips.stream()
      .filter(trip -> trip.getStopTimes().getFirst().getDepartureTime().compareTo("07:30:00") <= 0)
      .filter(trip -> trip.getStopTimes().getLast().getArrivalTime().compareTo("07:30:00") >= 0)
      .map(trip -> LiveVehicle.builder().trip(trip).delay(Duration.ZERO).delaySource(DelaySource.TRIP_UPDATES)
        .stopPredictions(List.of(new StopPrediction("End", end))).build())
      .toList();
  }

  private static RouteData data(List<LiveVehicle> vehicles, Instant fetchedAt, String... cancelledTripIds) {
    return RouteData.builder().status(RouteData.STATUS_OK).vehicles(vehicles).fetchedAt(fetchedAt)
      .tripUpdates(new GtfsTripUpdates(Map.of(), Set.of(cancelledTripIds), true)).build();
  }

  private void given(TransportMode mode, int routeGroup, RouteData data) {
    when(gtfsRealtimeService.getRouteData(mode, routeGroup, false)).thenReturn(data);
  }

  @BeforeEach
  void everythingRunsAsItShould() {
    List<GtfsTripInfo> all = new ArrayList<>(trains);
    all.addAll(buses);
    when(gtfsAccessService.getDataset()).thenReturn(dataset(DATE, all));
    given(TransportMode.TRAIN, 1, data(punctual(trains), NOW));
    given(TransportMode.BUS, 2, data(punctual(buses), NOW));
    given(TransportMode.METRO, 1, data(List.of(), NOW));
  }

  @Test
  void anOrdinaryMorningIsGreen() {
    CommuteReport report = service.createReport(CommuteLeg.MORNING, NOW);

    assertThat(report.getVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(report.getBus().getVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(report.getTrain().getGaps()).hasSize(2);
    assertThat(report.getTrain().getTripCounts()).containsKeys(CommuteTripStatus.PASSED, CommuteTripStatus.NOT_STARTED);
    assertThat(report.isCancellationsKnown()).isTrue();
  }

  @Test
  void theWorstPartDecides() {
    given(TransportMode.BUS, 2, data(List.of(), NOW));

    CommuteReport report = service.createReport(CommuteLeg.MORNING, NOW);

    assertThat(report.getTrain().getVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(report.getVerdict()).isEqualTo(CommuteVerdict.RED);
  }

  @Test
  void trainsCancelledAheadOfTimeAreSeenBeforeTheyWouldHaveStarted() {
    given(TransportMode.TRAIN, 1, data(punctual(trains), NOW, "train08:00:00", "train08:10:00"));

    assertThat(service.createReport(CommuteLeg.MORNING, NOW).getTrain().getVerdict()).isEqualTo(CommuteVerdict.RED);
  }

  @Test
  void aFailedOldOrEmptyFeedIsUnknown() {
    given(TransportMode.TRAIN, 1, RouteData.builder().status("Failure: timeout").vehicles(List.of()).build());
    CommuteReport failed = service.createReport(CommuteLeg.MORNING, NOW);
    assertThat(failed.getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
    assertThat(failed.getTrain().getReasons()).containsExactly("ingen livedata");
    assertThat(failed.getTrain().getTravelWindow().from()).isEqualTo(Instant.parse("2026-09-01T06:00:00Z"));

    given(TransportMode.TRAIN, 1, data(punctual(trains), NOW.minus(Duration.ofMinutes(3))));
    assertThat(service.createReport(CommuteLeg.MORNING, NOW).getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);

    given(TransportMode.TRAIN, 1, data(List.of(), NOW));
    given(TransportMode.BUS, 2, data(List.of(), NOW));
    assertThat(service.createReport(CommuteLeg.MORNING, NOW).getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
  }

  @Test
  void theAfternoonHasNoBusAndCountsTheMetroHomewards() {
    GtfsTripInfo homewards = trip("home", METRO, SERVICE, new Call("9021001001131000", "07:20:00"),
      new Call("9021001001231000", "07:40:00"));
    GtfsTripInfo opposite = trip("away", METRO, SERVICE, new Call("9021001001231000", "07:20:00"),
      new Call("9021001001131000", "07:40:00"));
    given(TransportMode.METRO, 1, data(List.of(
      LiveVehicle.builder().trip(homewards).delay(Duration.ofSeconds(40)).delaySource(DelaySource.TRIP_UPDATES).build(),
      LiveVehicle.builder().trip(homewards).delay(Duration.ofMinutes(9)).delaySource(DelaySource.GEOMETRY).build(),
      LiveVehicle.builder().trip(opposite).build()), NOW));

    CommuteReport report = service.createReport(CommuteLeg.AFTERNOON, NOW);

    assertThat(report.getBus()).isNull();
    assertThat(report.getMetro().vehicles()).isEqualTo(2);
    assertThat(report.getMetro().measured()).isEqualTo(1);
    assertThat(report.getMetro().medianDelay()).isEqualTo(Duration.ofSeconds(40));
  }

  @Test
  void theWeatherIsOnlyForTheWalkHomeAndDoesNotAffectTheVerdict() {
    CommuteReport morning = service.createReport(CommuteLeg.MORNING, NOW);
    assertThat(morning.getWeather()).isNull();
    verifyNoInteractions(smhiProvider);

    when(smhiProvider.fetchForecast()).thenReturn(List.of());
    CommuteReport withoutForecast = service.createReport(CommuteLeg.AFTERNOON, NOW);
    assertThat(withoutForecast.getWeather()).isNull();

    CommuteWindow walk = new CommuteWindow(Instant.parse("2026-09-01T06:00:00Z"), Instant.parse("2026-09-01T06:30:00Z"));
    when(smhiProvider.fetchForecast()).thenReturn(List.of(WeatherHour.builder().window(walk).precipitation(30.0).build()));
    CommuteReport withForecast = service.createReport(CommuteLeg.AFTERNOON, NOW);
    assertThat(withForecast.getWeather().getWindow()).isEqualTo(walk);
    assertThat(withForecast.getWeather().getPrecipitation()).isEqualTo(30);
    assertThat(withForecast.getVerdict()).isEqualTo(withoutForecast.getVerdict());
  }

  @Test
  void aBrokenWindowStopsTheStartup() {
    assertThatThrownBy(() -> service("08:30-08:00")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service("08:30")).isInstanceOf(IllegalArgumentException.class);
  }
}
