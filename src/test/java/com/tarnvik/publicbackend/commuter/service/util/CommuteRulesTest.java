package com.tarnvik.publicbackend.commuter.service.util;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTripStatus;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Minutes are counted from an arbitrary moment. The span is 0-120 and the judged window 45-75. */
class CommuteRulesTest {
  private static final Instant START = Instant.parse("2026-09-01T10:00:00Z");
  private static final CommuteWindow SPAN = window(0, 120);
  private static final CommuteWindow WINDOW = window(45, 75);

  private static Instant at(int minute) {
    return START.plus(Duration.ofMinutes(minute));
  }

  private static CommuteWindow window(int from, int to) {
    return new CommuteWindow(at(from), at(to));
  }

  private static CommuteTrip running(int minute, int delayMinutes) {
    return trip(minute, CommuteTripStatus.ON_ITS_WAY, Duration.ofMinutes(delayMinutes));
  }

  private static CommuteTrip withoutDelay(int minute, CommuteTripStatus status) {
    return trip(minute, status, null);
  }

  private static CommuteTrip trip(int minute, CommuteTripStatus status, Duration delay) {
    boolean absent = status == CommuteTripStatus.MISSING || status == CommuteTripStatus.CANCELLED;
    Instant expected = delay == null ? at(minute) : at(minute).plus(delay);
    return CommuteTrip.builder()
      .tripId("t" + minute).status(status).scheduled(at(minute)).expected(absent ? null : expected).delay(delay)
      .build();
  }

  /** A train every {@code headway} minutes over the whole span, all equally late. */
  private static List<CommuteTrip> trains(int headway, int delayMinutes) {
    List<CommuteTrip> trips = new ArrayList<>();
    for (int minute = headway; minute < 120; minute += headway) {
      trips.add(running(minute, delayMinutes));
    }
    return trips;
  }

  private static void replace(List<CommuteTrip> trips, CommuteTrip replacement) {
    trips.replaceAll(trip -> trip.getTripId().equals(replacement.getTripId()) ? replacement : trip);
  }

  private static CommuteAssessment assessTrains(List<CommuteTrip> trips) {
    return CommuteRules.assessTrains(trips, WINDOW, WINDOW, SPAN);
  }

  @Test
  void trainsAllTenMinutesLateButEvenlySpacedAreGreen() {
    CommuteAssessment assessment = assessTrains(trains(10, 10));

    assertThat(assessment.getVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(assessment.getGaps().getFirst().expected()).isEqualTo(Duration.ofMinutes(10));
  }

  @Test
  void finishedTrainsDoNotOpenAGapInFrontOfAnEvenlyLateLine() {
    List<CommuteTrip> trips = trains(15, 10);
    replace(trips, withoutDelay(15, CommuteTripStatus.ENDED));
    replace(trips, withoutDelay(30, CommuteTripStatus.ENDED));
    replace(trips, withoutDelay(45, CommuteTripStatus.ENDED));

    assertThat(assessTrains(trips).getVerdict()).isEqualTo(CommuteVerdict.GREEN);
  }

  @Test
  void aSparseTimetableIsJudgedAgainstItself() {
    CommuteAssessment assessment = assessTrains(trains(30, 0));

    assertThat(assessment.getVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(assessment.getGaps().getFirst().timetabled()).isEqualTo(Duration.ofMinutes(30));
  }

  @Test
  void oneCancelledTrainOpensAYellowGap() {
    List<CommuteTrip> trips = trains(10, 0);
    replace(trips, withoutDelay(60, CommuteTripStatus.CANCELLED));

    CommuteAssessment assessment = assessTrains(trips);

    assertThat(assessment.getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
    assertThat(assessment.getGaps().getFirst().excess()).isEqualTo(Duration.ofMinutes(10));
  }

  @Test
  void aLongGapIsRed() {
    List<CommuteTrip> trips = trains(10, 0);
    replace(trips, withoutDelay(60, CommuteTripStatus.CANCELLED));
    replace(trips, withoutDelay(70, CommuteTripStatus.CANCELLED));

    assertThat(assessTrains(trips).getVerdict()).isEqualTo(CommuteVerdict.RED);
  }

  @Test
  void theGapLimitsThemselvesBelongToTheMilderVerdict() {
    List<CommuteTrip> fiveLonger = trains(10, 0);
    replace(fiveLonger, running(60, 5));
    List<CommuteTrip> fifteenLonger = trains(15, 0);
    replace(fifteenLonger, withoutDelay(60, CommuteTripStatus.CANCELLED));

    assertThat(assessTrains(fiveLonger).getVerdict()).isEqualTo(CommuteVerdict.GREEN);
    assertThat(assessTrains(fifteenLonger).getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
  }

  @Test
  void aStuckTrainOpensAGapAtItsPlace() {
    List<CommuteTrip> trips = trains(15, 0);
    replace(trips, running(60, 14));

    assertThat(assessTrains(trips).getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
  }

  @Test
  void aGapOutsideTheWindowIsIgnored() {
    List<CommuteTrip> trips = trains(10, 0);
    replace(trips, withoutDelay(100, CommuteTripStatus.CANCELLED));

    assertThat(assessTrains(trips).getVerdict()).isEqualTo(CommuteVerdict.GREEN);
  }

  @Test
  void theReasonsSayWhichPeriodAGapIsAbout() {
    List<CommuteTrip> trips = trains(10, 0);
    replace(trips, withoutDelay(80, CommuteTripStatus.CANCELLED));

    CommuteAssessment assessment = CommuteRules.assessTrains(trips, window(20, 50), window(75, 100), SPAN);

    assertThat(assessment.getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
    assertThat(assessment.getReasons()).containsExactly(
      "längsta lucka när du åker 20 min (tidtabell 10)",
      "längsta lucka senaste halvtimmen 10 min (tidtabell 10)");
  }

  @Test
  void mostStartedTrainsMissingIsRed() {
    List<CommuteTrip> trips = List.of(
      withoutDelay(10, CommuteTripStatus.MISSING),
      withoutDelay(20, CommuteTripStatus.MISSING),
      running(30, 0),
      withoutDelay(60, CommuteTripStatus.NOT_STARTED),
      withoutDelay(90, CommuteTripStatus.NOT_STARTED));

    assertThat(assessTrains(trips).getVerdict()).isEqualTo(CommuteVerdict.RED);
  }

  @Test
  void aTimetableAloneIsNeverGreen() {
    List<CommuteTrip> trips = List.of(
      withoutDelay(20, CommuteTripStatus.ENDED),
      withoutDelay(40, CommuteTripStatus.NOT_STARTED),
      withoutDelay(60, CommuteTripStatus.NOT_STARTED),
      withoutDelay(80, CommuteTripStatus.NOT_STARTED));

    assertThat(assessTrains(trips).getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
  }

  @Test
  void unknownDelaysAreNotTakenForPunctuality() {
    List<CommuteTrip> trips = trains(10, 0);
    trips.replaceAll(trip -> withoutDelay((int) Duration.between(START, trip.getScheduled()).toMinutes(),
      CommuteTripStatus.ON_ITS_WAY));

    CommuteAssessment assessment = assessTrains(trips);

    assertThat(assessment.getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
    assertThat(assessment.getUnknownDelays()).isEqualTo(trips.size());
  }

  @Test
  void anEmptyTimetableIsUnknown() {
    assertThat(assessTrains(List.of()).getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
    assertThat(CommuteRules.assessBuses(List.of(), WINDOW).getVerdict()).isEqualTo(CommuteVerdict.UNKNOWN);
  }

  @Test
  void busesMostlyRunningAndMostlyOnTimeAreGreen() {
    List<CommuteTrip> trips = List.of(running(10, 0), running(20, 4), running(30, 12),
      withoutDelay(40, CommuteTripStatus.MISSING));

    assertThat(CommuteRules.assessBuses(trips, WINDOW).getVerdict()).isEqualTo(CommuteVerdict.GREEN);
  }

  @Test
  void busesMostlyLateAreYellow() {
    List<CommuteTrip> trips = List.of(running(10, 5), running(20, 8), running(30, 0));

    assertThat(CommuteRules.assessBuses(trips, WINDOW).getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
  }

  @Test
  void noBusesAtAllIsRedOnlyWhenAtLeastTwoShouldRun() {
    CommuteTrip first = withoutDelay(10, CommuteTripStatus.MISSING);
    CommuteTrip second = withoutDelay(20, CommuteTripStatus.MISSING);

    assertThat(CommuteRules.assessBuses(List.of(first, second), WINDOW).getVerdict()).isEqualTo(CommuteVerdict.RED);
    assertThat(CommuteRules.assessBuses(List.of(first), WINDOW).getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
  }

  @Test
  void aBusCancelledWhenTravellingIsYellowHoweverWellTheRestRun() {
    List<CommuteTrip> trips = List.of(running(10, 0), running(20, 0), running(30, 0),
      withoutDelay(60, CommuteTripStatus.CANCELLED));

    CommuteAssessment assessment = CommuteRules.assessBuses(trips, WINDOW);

    assertThat(assessment.getVerdict()).isEqualTo(CommuteVerdict.YELLOW);
    assertThat(assessment.getReasons()).containsExactly(
      "3 av 4 bussar kör", "1 buss inställd när du åker", "3 av 3 mindre än 5 min sena");
  }

  @Test
  void unknownIsWorseThanGreenButNeverHidesAProblem() {
    assertThat(CommuteVerdict.worst(CommuteVerdict.GREEN, CommuteVerdict.UNKNOWN)).isEqualTo(CommuteVerdict.UNKNOWN);
    assertThat(CommuteVerdict.worst(CommuteVerdict.UNKNOWN, CommuteVerdict.YELLOW)).isEqualTo(CommuteVerdict.YELLOW);
  }
}
