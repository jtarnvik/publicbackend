package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWeather;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.domain.entity.TransportMode;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsStopInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsStopTimeInfo;
import com.tarnvik.publicbackend.commuter.model.gtfs.ScheduledCall;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.DelaySource;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.GroupKey;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.LiveVehicle;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.RouteData;
import com.tarnvik.publicbackend.commuter.model.gtfs.livetraffic.util.GtfsUtil;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.smhi.SmhiProvider;
import com.tarnvik.publicbackend.commuter.service.util.CommuteRules;
import com.tarnvik.publicbackend.commuter.service.util.CommuteTripUtil;
import com.tarnvik.publicbackend.commuter.service.util.CommuteWeatherUtil;
import com.tarnvik.publicbackend.commuter.service.util.GtfsTimeUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;

/**
 * Answers whether a commute looks like going smoothly, from the timetable and the live vehicles.
 * <p>
 * It looks at two things for each part of the trip: how the traffic has been flowing during the last
 * {@link #RECENT}, and what is known about the time of travel itself. The first is most of the evidence, because
 * the report is made before the vehicles to be travelled with have set out.
 */
@Service
@Slf4j
public class CommuteService {
  private static final GroupKey TRAINS = new GroupKey(TransportMode.TRAIN, 1);
  private static final GroupKey BUSES = new GroupKey(TransportMode.BUS, 2);
  private static final GroupKey METROS = new GroupKey(TransportMode.METRO, 1);

  private static final String BUS_SKOGSLOPARVAGEN = "9021001012273000";
  private static final String BUS_SPANGA = "9021001012138000";
  private static final String TRAIN_SPANGA = "9021001006041000";
  private static final String TRAIN_ODENPLAN = "9021001005320000";
  private static final String TRAIN_SUNDBYBERG = "9021001006031000";
  private static final String METRO_BROMMAPLAN = "9021001001231000";
  private static final String METRO_ODENPLAN = "9021001001131000";

  /** The message calls this "senaste halvtimmen", see {@link CommuteRules#assessTrains}. */
  static final Duration RECENT = Duration.ofMinutes(30);

  /** How far outside the judged windows to look for trips. See {@link CommuteRules#assessTrains}. */
  static final Duration MARGIN = Duration.ofMinutes(45);

  /** Older realtime data than this says nothing about the traffic now. */
  static final Duration MAX_DATA_AGE = Duration.ofMinutes(2);

  /** One ride, between two parent stations. */
  private record Ride(GroupKey groupKey, String fromStationId, String toStationId) {}

  /** A stretch of the day, the same every day: when a vehicle might be boarded, or when the walk takes place. */
  private record TimesOfDay(LocalTime from, LocalTime to) {
    static TimesOfDay parse(String text) {
      String[] parts = text.split("-");
      if (parts.length != 2) {
        throw new IllegalArgumentException("Not a HH:mm-HH:mm window: " + text);
      }
      TimesOfDay times = new TimesOfDay(LocalTime.parse(parts[0].trim()), LocalTime.parse(parts[1].trim()));
      if (!times.from().isBefore(times.to())) {
        throw new IllegalArgumentException("Window ends before it starts: " + text);
      }
      return times;
    }

    CommuteWindow on(LocalDate date) {
      return new CommuteWindow(GtfsTimeUtil.toInstant(date.atTime(from)), GtfsTimeUtil.toInstant(date.atTime(to)));
    }
  }

  private final GtfsAccessService gtfsAccessService;
  private final GtfsRealtimeService gtfsRealtimeService;
  private final SmhiProvider smhiProvider;
  private final TimesOfDay morningBus;
  private final TimesOfDay morningTrain;
  private final TimesOfDay afternoonTrain;
  private final TimesOfDay walk;

  public CommuteService(GtfsAccessService gtfsAccessService, GtfsRealtimeService gtfsRealtimeService,
                        SmhiProvider smhiProvider,
                        @Value("${app.commute.morning-bus-window}") String morningBusWindow,
                        @Value("${app.commute.morning-train-window}") String morningTrainWindow,
                        @Value("${app.commute.afternoon-train-window}") String afternoonTrainWindow,
                        @Value("${app.commute.walk-window}") String walkWindow) {
    this.gtfsAccessService = gtfsAccessService;
    this.gtfsRealtimeService = gtfsRealtimeService;
    this.smhiProvider = smhiProvider;
    this.morningBus = TimesOfDay.parse(morningBusWindow);
    this.morningTrain = TimesOfDay.parse(morningTrainWindow);
    this.afternoonTrain = TimesOfDay.parse(afternoonTrainWindow);
    this.walk = TimesOfDay.parse(walkWindow);
  }

  public CommuteReport createReport(CommuteLeg leg) {
    return createReport(leg, Instant.now());
  }

  CommuteReport createReport(CommuteLeg leg, Instant now) {
    RouteData trains = routeData(TRAINS);
    RouteData buses = routeData(BUSES);
    RouteData metros = routeData(METROS);
    // A line can be empty, but not all of them at once while the timetable has trips on them.
    boolean feedEmpty = Stream.of(trains, buses, metros).allMatch(data -> data.getVehicles().isEmpty());

    CommuteAssessment bus = null;
    CommuteAssessment train;
    CommuteMetro metro;
    CommuteWeather weather = null;
    if (leg == CommuteLeg.MORNING) {
      bus = assess(new Ride(BUSES, BUS_SKOGSLOPARVAGEN, BUS_SPANGA), buses, feedEmpty, morningBus, now);
      train = assess(new Ride(TRAINS, TRAIN_SPANGA, TRAIN_ODENPLAN), trains, feedEmpty, morningTrain, now);
      metro = summarise(metros, METRO_BROMMAPLAN, METRO_ODENPLAN);
    } else {
      train = assess(new Ride(TRAINS, TRAIN_ODENPLAN, TRAIN_SUNDBYBERG), trains, feedEmpty, afternoonTrain, now);
      metro = summarise(metros, METRO_ODENPLAN, METRO_BROMMAPLAN);
      weather = CommuteWeatherUtil.summarise(smhiProvider.fetchForecast(), walk.on(GtfsTimeUtil.toLocalDate(now)));
    }
    return CommuteReport.builder()
      .leg(leg)
      .createdAt(now)
      .verdict(bus == null ? train.getVerdict() : CommuteVerdict.worst(bus.getVerdict(), train.getVerdict()))
      .bus(bus)
      .train(train)
      .metro(metro)
      .weather(weather)
      .cancellationsKnown(trains.getTripUpdates().available())
      .build();
  }

  private RouteData routeData(GroupKey groupKey) {
    return gtfsRealtimeService.getRouteData(groupKey.transportMode(), groupKey.routeGroup(), false);
  }

  private CommuteAssessment assess(Ride ride, RouteData data, boolean feedEmpty, TimesOfDay boardingTimes,
                                   Instant now) {
    CommuteWindow travel = boardingTimes.on(GtfsTimeUtil.toLocalDate(now));
    return assess(ride, data, feedEmpty, travel, now).toBuilder().travelWindow(travel).build();
  }

  private CommuteAssessment assess(Ride ride, RouteData data, boolean feedEmpty, CommuteWindow travel, Instant now) {
    if (!data.isOk()) {
      // The status can hold an exception message, which has no place in a push.
      log.warn("Commute report without live data for {}: {}", ride.groupKey(), data.getStatus());
      return CommuteAssessment.unknown("ingen livedata");
    }
    if (data.getFetchedAt() == null || data.getFetchedAt().isBefore(now.minus(MAX_DATA_AGE))) {
      return CommuteAssessment.unknown("livedatan är för gammal");
    }
    if (feedEmpty) {
      return CommuteAssessment.unknown("livedatan saknar fordon på alla linjer");
    }
    LocalDate today = GtfsTimeUtil.toLocalDate(now);
    CommuteWindow recent = new CommuteWindow(now.minus(RECENT), now);
    CommuteWindow span = span(recent, travel);
    List<ScheduledCall> calls = gtfsAccessService.getDataset().findScheduledCalls(
      ride.groupKey(), ride.fromStationId(), ride.toStationId(), today, span.from(), span.to());
    List<CommuteTrip> trips = CommuteTripUtil.match(calls, data.getVehicles(), data.getTripUpdates(), now);
    if (ride.groupKey().transportMode() == TransportMode.BUS) {
      return CommuteRules.assessBuses(trips, travel);
    }
    return CommuteRules.assessTrains(trips, recent, travel, span);
  }

  /** Both windows and everything between them, with the margin outside. */
  private static CommuteWindow span(CommuteWindow recent, CommuteWindow travel) {
    Instant from = recent.from().isBefore(travel.from()) ? recent.from() : travel.from();
    Instant to = recent.to().isAfter(travel.to()) ? recent.to() : travel.to();
    return new CommuteWindow(from.minus(MARGIN), to.plus(MARGIN));
  }

  /**
   * Counts vehicles rather than comparing with the timetable: the metro group is always cropped to its focus
   * window, so a train still outside it would look missing. Only delays SL has measured are used, since the
   * geometric ones are biased in the same direction and must not be averaged.
   */
  private static CommuteMetro summarise(RouteData data, String fromStationId, String toStationId) {
    List<LiveVehicle> vehicles = data.getVehicles().stream()
      .filter(vehicle -> callsInOrder(vehicle.getTrip().getStopTimes(), fromStationId, toStationId))
      .toList();
    List<Duration> delays = vehicles.stream()
      .filter(vehicle -> vehicle.getDelaySource() == DelaySource.TRIP_UPDATES)
      .map(LiveVehicle::getDelay)
      .sorted()
      .toList();
    Duration median = delays.isEmpty() ? null : delays.get(delays.size() / 2);
    return new CommuteMetro(vehicles.size(), delays.size(), median);
  }

  private static boolean callsInOrder(List<GtfsStopTimeInfo> stopTimes, String fromStationId, String toStationId) {
    List<String> stationIds = stopTimes.stream()
      .map(stopTime -> GtfsUtil.getSafeParent(stopTime.getStop()).map(GtfsStopInfo::getStopId).orElse(""))
      .toList();
    int from = stationIds.indexOf(fromStationId);
    return from >= 0 && stationIds.lastIndexOf(toStationId) > from;
  }
}
