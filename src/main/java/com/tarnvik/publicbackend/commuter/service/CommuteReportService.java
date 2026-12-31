package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.model.domain.repository.SavedCommuteReportRepository;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import com.tarnvik.publicbackend.commuter.service.util.CommuteMessageUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Makes a commute report, sends it and saves it.
 * <p>
 * Silence is supposed to mean that something is broken, so whatever goes wrong here, a push is still attempted.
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
  private final Duration retryDelay;

  @Autowired
  public CommuteReportService(CommuteService commuteService, PushoverProvider pushoverProvider,
                              SavedCommuteReportRepository savedCommuteReportRepository) {
    this(commuteService, pushoverProvider, savedCommuteReportRepository, RETRY_DELAY);
  }

  CommuteReportService(CommuteService commuteService, PushoverProvider pushoverProvider,
                       SavedCommuteReportRepository savedCommuteReportRepository, Duration retryDelay) {
    this.commuteService = commuteService;
    this.pushoverProvider = pushoverProvider;
    this.savedCommuteReportRepository = savedCommuteReportRepository;
    this.retryDelay = retryDelay;
  }

  /**
   * Holds on to the calling thread for a couple of minutes if the bus or the train can't be judged, except for
   * {@link CommuteReportKind#MANUAL}: somebody is waiting for that one, and Cloudflare gives up after 100 s.
   */
  public CommuteDelivery send(CommuteLeg leg, CommuteReportKind kind) {
    CommuteReport report;
    CommuteMessage message;
    try {
      report = kind == CommuteReportKind.MANUAL ? commuteService.createReport(leg) : createReportPatiently(leg);
      message = CommuteMessageUtil.toMessage(report);
    } catch (RuntimeException e) {
      log.error("Failed to make the commute report for {}", leg, e);
      CommuteMessage failure = CommuteMessageUtil.failureMessage(leg);
      return new CommuteDelivery(failure, pushoverProvider.sendCommuteReport(failure));
    }
    boolean sent = pushoverProvider.sendCommuteReport(message);
    log.info("Commute report {} {}: {}, sent: {}", kind, leg, report.getVerdict(), sent);
    save(report, kind, message, sent);
    return new CommuteDelivery(message, sent);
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
