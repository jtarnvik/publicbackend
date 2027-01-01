package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.commute.OfficeDay;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.model.domain.repository.SavedCommuteReportRepository;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import com.tarnvik.publicbackend.commuter.service.util.CommuteMessageUtil;
import com.tarnvik.publicbackend.commuter.service.util.GtfsTimeUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Makes a commute report, sends it and saves it.
 * <p>
 * Silence is supposed to mean that something is broken, so whatever goes wrong here, a push is still attempted.
 * The exceptions are a day that is known not to be an office day, and a {@link CommuteReportKind#RECHECK} that agrees
 * with what the phone already says.
 * <p>
 * <b>Deliberately not transactional.</b> Making and sending a report can take minutes, and the only thing written
 * is one row at the end, which the repository gives a transaction of its own.
 */
@Service
@Slf4j
public class CommuteReportService {
  /** A cold or failed realtime fetch gives unknown, and is usually over by the next try. */
  private static final int MAX_RETRIES = 2;
  private static final Duration RETRY_DELAY = Duration.ofMinutes(1);

  private final CommuteService commuteService;
  private final PushoverProvider pushoverProvider;
  private final SavedCommuteReportRepository savedCommuteReportRepository;
  private final OfficeDayService officeDayService;
  private final Duration retryDelay;

  @Autowired
  public CommuteReportService(CommuteService commuteService, PushoverProvider pushoverProvider,
                              SavedCommuteReportRepository savedCommuteReportRepository,
                              OfficeDayService officeDayService) {
    this(commuteService, pushoverProvider, savedCommuteReportRepository, officeDayService, RETRY_DELAY);
  }

  CommuteReportService(CommuteService commuteService, PushoverProvider pushoverProvider,
                       SavedCommuteReportRepository savedCommuteReportRepository, OfficeDayService officeDayService,
                       Duration retryDelay) {
    this.commuteService = commuteService;
    this.pushoverProvider = pushoverProvider;
    this.savedCommuteReportRepository = savedCommuteReportRepository;
    this.officeDayService = officeDayService;
    this.retryDelay = retryDelay;
  }

  /**
   * Does nothing if the calendar says that today is not an office day. If the calendar can't be read the report is
   * sent anyway, with a line that says why: one push too many is better than one too few.
   */
  public void sendIfOfficeDay(CommuteLeg leg, CommuteReportKind kind) {
    OfficeDay today = checkToday();
    if (today == OfficeDay.NO) {
      log.info("Commute report {} {}: not an office day", kind, leg);
      return;
    }
    send(leg, kind, today == OfficeDay.UNKNOWN);
  }

  private OfficeDay checkToday() {
    try {
      return officeDayService.check(GtfsTimeUtil.toLocalDate(Instant.now()));
    } catch (RuntimeException e) {
      // The type only, since a message could contain the link to the calendar, which works as a password.
      log.error("Failed to find out whether today is an office day: {}", e.getClass().getSimpleName());
      return OfficeDay.UNKNOWN;
    }
  }

  /**
   * Sends without asking the calendar.
   * <p>
   * Holds on to the calling thread for a couple of minutes if the bus or the train can't be judged, except for
   * {@link CommuteReportKind#MANUAL}: somebody is waiting for that one, and Cloudflare gives up after 100 s.
   * <p>
   * A {@link CommuteReportKind#RECHECK} is sent only if the bus or the train has another verdict than in the latest
   * report sent today, or if none was sent today. It is saved either way.
   */
  public CommuteDelivery send(CommuteLeg leg, CommuteReportKind kind) {
    return send(leg, kind, false);
  }

  private CommuteDelivery send(CommuteLeg leg, CommuteReportKind kind, boolean calendarUnreadable) {
    CommuteReport report;
    CommuteMessage message;
    boolean unchanged;
    try {
      report = kind == CommuteReportKind.MANUAL ? commuteService.createReport(leg) : createReportPatiently(leg);
      SavedCommuteReport previous = kind == CommuteReportKind.RECHECK ? latestSentToday(leg) : null;
      unchanged = previous != null && hasSameVerdicts(previous, report);
      message = previous == null || unchanged
        ? CommuteMessageUtil.toMessage(report) : CommuteMessageUtil.toChangedMessage(report);
      message = calendarUnreadable ? CommuteMessageUtil.withCalendarWarning(message) : message;
    } catch (RuntimeException e) {
      log.error("Failed to make the commute report for {}", leg, e);
      CommuteMessage failure = CommuteMessageUtil.failureMessage(leg);
      failure = calendarUnreadable ? CommuteMessageUtil.withCalendarWarning(failure) : failure;
      return new CommuteDelivery(failure, pushoverProvider.sendCommuteReport(failure));
    }
    if (unchanged) {
      log.info("Commute report {} {}: still {}, not sent", kind, leg, report.getVerdict());
      save(report, kind, message, false);
      return new CommuteDelivery(message, false);
    }
    boolean sent = pushoverProvider.sendCommuteReport(message);
    log.info("Commute report {} {}: {}, sent: {}", kind, leg, report.getVerdict(), sent);
    save(report, kind, message, sent);
    return new CommuteDelivery(message, sent);
  }

  /**
   * Null if nothing was sent, or if that can't be found out: one push too many is better than one too few. Manual
   * reports are ignored, since trying the feature out must not silence the real thing.
   */
  private SavedCommuteReport latestSentToday(CommuteLeg leg) {
    LocalDateTime earliest = GtfsTimeUtil.startOfDayInJvmTime(GtfsTimeUtil.toLocalDate(Instant.now()));
    try {
      return savedCommuteReportRepository
        .findFirstByLegAndSentTrueAndKindNotAndCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
          leg, CommuteReportKind.MANUAL, earliest)
        .orElse(null);
    } catch (RuntimeException e) {
      log.error("Failed to look up the latest commute report for {}", leg, e);
      return null;
    }
  }

  /** Looks at the parts, since a problem that has moved from the bus to the train leaves the overall verdict as it was. */
  private static boolean hasSameVerdicts(SavedCommuteReport previous, CommuteReport report) {
    CommuteVerdict bus = report.getBus() == null ? null : report.getBus().getVerdict();
    return previous.getBusVerdict() == bus && previous.getTrainVerdict() == report.getTrain().getVerdict();
  }

  private CommuteReport createReportPatiently(CommuteLeg leg) {
    CommuteReport report = commuteService.createReport(leg);
    for (int retry = 1; retry <= MAX_RETRIES && hasUnknownPart(report); retry++) {
      log.warn("Parts of the commute report for {} are unknown, retry {} of {} in {}", leg, retry, MAX_RETRIES, retryDelay);
      try {
        Thread.sleep(retryDelay);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return report;
      }
      report = commuteService.createReport(leg);
    }
    return report;
  }

  /** Looks at the parts, since a problem on one of them hides an unknown one in the overall verdict. */
  private static boolean hasUnknownPart(CommuteReport report) {
    return isUnknown(report.getBus()) || isUnknown(report.getTrain());
  }

  private static boolean isUnknown(CommuteAssessment assessment) {
    return assessment != null && assessment.getVerdict() == CommuteVerdict.UNKNOWN;
  }

  /** The push has already gone out, so a failure is only logged. */
  private void save(CommuteReport report, CommuteReportKind kind, CommuteMessage message, boolean sent) {
    try {
      savedCommuteReportRepository.save(SavedCommuteReport.from(report, kind, message, sent));
    } catch (RuntimeException e) {
      log.error("Failed to save the commute report for {}", report.getLeg(), e);
    }
  }
}
