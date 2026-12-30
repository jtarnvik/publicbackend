package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteGap;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTripStatus;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Decides whether the traffic looks good enough. The limits are first guesses, kept together here to be tuned.
 * <p>
 * <b>Trains and buses are judged differently because they are used differently.</b> The train is taken from the
 * platform whenever one comes, so lateness is irrelevant and only the wait between trains counts: a line where
 * every train is ten minutes late is running perfectly well. The bus is a particular departure, so there
 * punctuality is the question.
 */
public class CommuteRules {
  /** How much longer than the timetable's own longest wait the longest wait may be. */
  static final Duration GAP_YELLOW = Duration.ofMinutes(5);
  static final Duration GAP_RED = Duration.ofMinutes(15);

  /** A bus this late or more is not on time. */
  static final Duration BUS_LATE = Duration.ofMinutes(5);

  /** One vehicle that does not report proves nothing, so red for missing traffic takes at least two. */
  static final int MIN_MISSING_FOR_RED = 2;

  private CommuteRules() {}

  /**
   * @param trips   every train within {@code span}, in timetable order
   * @param windows the times at the stop to judge
   * @param span    wider than the windows on both sides, so that late trains shifting into a window, and trains
   *                shifting out of it, are both accounted for
   */
  public static CommuteAssessment assessTrains(List<CommuteTrip> trips, List<CommuteWindow> windows,
                                               CommuteWindow span) {
    if (trips.isEmpty()) {
      return CommuteAssessment.unknown("No trains in the timetable");
    }
    List<Instant> timetabled = trips.stream().map(CommuteTrip::getScheduled).toList();
    List<Instant> expected = expectedDepartures(trips);
    List<CommuteGap> gaps = windows.stream()
      .map(window -> new CommuteGap(window, longestGap(timetabled, window, span), longestGap(expected, window, span)))
      .toList();

    List<String> reasons = new ArrayList<>();
    CommuteVerdict verdict = CommuteVerdict.GREEN;
    for (CommuteGap gap : gaps) {
      verdict = CommuteVerdict.worst(verdict, assessGap(gap.excess()));
      reasons.add("Longest gap %d min, timetable %d min".formatted(
        gap.expected().toMinutes(), gap.timetabled().toMinutes()));
    }
    long observed = observed(trips).size();
    long missing = count(trips, CommuteTripStatus.MISSING);
    if (missing >= MIN_MISSING_FOR_RED && missing > observed) {
      verdict = CommuteVerdict.RED;
      reasons.add("%d of %d started trains are missing".formatted(missing, missing + observed));
    }
    return assessment(trips, verdict, reasons).gaps(gaps).build();
  }

  /**
   * @param trips        every bus on the road or due around the time of travel
   * @param travelWindow when the traveller boards. A cancelled bus here is a problem by itself
   */
  public static CommuteAssessment assessBuses(List<CommuteTrip> trips, CommuteWindow travelWindow) {
    if (trips.isEmpty()) {
      return CommuteAssessment.unknown("No buses in the timetable");
    }
    List<CommuteTrip> observed = observed(trips);
    long absent = count(trips, CommuteTripStatus.MISSING) + count(trips, CommuteTripStatus.CANCELLED);
    long due = observed.size() + absent;
    List<String> reasons = new ArrayList<>();
    reasons.add("%d of %d buses running".formatted(observed.size(), due));

    CommuteVerdict verdict = CommuteVerdict.GREEN;
    if (observed.isEmpty() && absent >= MIN_MISSING_FOR_RED) {
      verdict = CommuteVerdict.RED;
    } else if (due > 0 && !isMost(observed.size(), due)) {
      verdict = CommuteVerdict.YELLOW;
    }

    long cancelledWhenTravelling = trips.stream()
      .filter(trip -> trip.getStatus() == CommuteTripStatus.CANCELLED)
      .filter(trip -> !trip.getScheduled().isBefore(travelWindow.from()))
      .filter(trip -> !trip.getScheduled().isAfter(travelWindow.to()))
      .count();
    if (cancelledWhenTravelling > 0) {
      verdict = CommuteVerdict.worst(verdict, CommuteVerdict.YELLOW);
      reasons.add("%d cancelled around the time of travel".formatted(cancelledWhenTravelling));
    }

    List<Duration> delays = observed.stream().map(CommuteTrip::getDelay).filter(delay -> delay != null).toList();
    long punctual = delays.stream().filter(delay -> delay.compareTo(BUS_LATE) < 0).count();
    if (!delays.isEmpty()) {
      reasons.add("%d of %d less than %d min late".formatted(punctual, delays.size(), BUS_LATE.toMinutes()));
      if (!isMost(punctual, delays.size())) {
        verdict = CommuteVerdict.worst(verdict, CommuteVerdict.YELLOW);
      }
    }
    return assessment(trips, verdict, reasons).build();
  }

  private static CommuteVerdict assessGap(Duration excess) {
    if (excess.compareTo(GAP_RED) > 0) {
      return CommuteVerdict.RED;
    }
    return excess.compareTo(GAP_YELLOW) > 0 ? CommuteVerdict.YELLOW : CommuteVerdict.GREEN;
  }

  /** Adds the numbers, and withholds a green verdict that too little evidence stands behind. */
  private static CommuteAssessment.CommuteAssessmentBuilder assessment(List<CommuteTrip> trips,
                                                                       CommuteVerdict verdict, List<String> reasons) {
    List<CommuteTrip> observed = observed(trips);
    long unknownDelays = observed.stream().filter(trip -> trip.getDelay() == null).count();
    long measured = observed.size() - unknownDelays;
    long notStarted = count(trips, CommuteTripStatus.NOT_STARTED);
    if (notStarted > 0) {
      reasons.add("%d not started, assumed to follow the timetable".formatted(notStarted));
    }
    CommuteVerdict supported = verdict;
    if (verdict == CommuteVerdict.GREEN && !isMost(measured, observed.size())) {
      supported = CommuteVerdict.UNKNOWN;
      reasons.add(observed.isEmpty() ? "No running vehicle to judge by" : "Too few measured delays to judge by");
    }
    Map<CommuteTripStatus, Long> tripCounts = trips.stream()
      .collect(Collectors.groupingBy(CommuteTrip::getStatus, TreeMap::new, Collectors.counting()));
    return CommuteAssessment.builder()
      .verdict(supported)
      .reasons(reasons)
      .tripCounts(tripCounts)
      .unknownDelays(unknownDelays)
      .trips(trips);
  }

  /**
   * When each train left or will leave. A missing or cancelled one contributes nothing, which is what opens a
   * gap.
   * <p>
   * A train known to have run but not how late borrows the delay of the next one measured. Taking it as punctual
   * would open a false gap in front of the first measured train whenever the whole line is evenly late. Trains
   * are also never expected early, since they wait for their departure time.
   */
  private static List<Instant> expectedDepartures(List<CommuteTrip> trips) {
    List<Instant> departures = new ArrayList<>();
    Duration nextMeasured = Duration.ZERO;
    for (CommuteTrip trip : trips.reversed()) {
      if (trip.getExpected() == null) {
        continue;
      }
      Duration delay = trip.getDelay();
      if (delay != null) {
        nextMeasured = delay;
      } else {
        delay = trip.getStatus() == CommuteTripStatus.NOT_STARTED ? Duration.ZERO : nextMeasured;
      }
      departures.add(trip.getScheduled().plus(delay.isNegative() ? Duration.ZERO : delay));
    }
    return departures;
  }

  /**
   * The longest wait anybody standing at the stop at some moment in the window has to live through, measured in
   * full even where it starts before the window or ends after it. The ends of the span close off the first and
   * last wait, so that no trains at all is one long gap rather than none.
   */
  private static Duration longestGap(List<Instant> departures, CommuteWindow window, CommuteWindow span) {
    List<Instant> points = new ArrayList<>();
    points.add(span.from());
    departures.stream()
      .filter(departure -> departure.isAfter(span.from()) && departure.isBefore(span.to()))
      .sorted()
      .forEach(points::add);
    points.add(span.to());

    Duration longest = Duration.ZERO;
    for (int i = 1; i < points.size(); i++) {
      Instant start = points.get(i - 1);
      Instant end = points.get(i);
      if (start.isBefore(window.to()) && end.isAfter(window.from())) {
        Duration gap = Duration.between(start, end);
        longest = gap.compareTo(longest) > 0 ? gap : longest;
      }
    }
    return longest;
  }

  private static List<CommuteTrip> observed(List<CommuteTrip> trips) {
    return trips.stream().filter(CommuteTrip::isObserved).toList();
  }

  private static long count(List<CommuteTrip> trips, CommuteTripStatus status) {
    return trips.stream().filter(trip -> trip.getStatus() == status).count();
  }

  /** More than half, so false when there is nothing at all. */
  private static boolean isMost(long part, long whole) {
    return part * 2 > whole;
  }
}
