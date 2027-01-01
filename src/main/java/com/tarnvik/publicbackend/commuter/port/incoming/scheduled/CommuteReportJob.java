package com.tarnvik.publicbackend.commuter.port.incoming.scheduled;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.service.CommuteReportService;
import com.tarnvik.publicbackend.commuter.service.OfficeWeekService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the commute reports, on office days, and once a week which days those are. Every schedule is off ({@code -}) unless the environment sets it, so development and
 * tests never send anything, and nobody's travel times end up in this public repository.
 */
@Component
@RequiredArgsConstructor
public class CommuteReportJob {
  private static final String ZONE = "Europe/Stockholm";

  private final CommuteReportService commuteReportService;
  private final OfficeWeekService officeWeekService;

  @Scheduled(cron = "${app.commute.morning-cron}", zone = ZONE)
  public void sendMorningReport() {
    commuteReportService.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);
  }

  /** A second look just before leaving, which stays silent unless something has changed. */
  @Scheduled(cron = "${app.commute.recheck-cron}", zone = ZONE)
  public void recheckMorningReport() {
    commuteReportService.sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.RECHECK);
  }

  @Scheduled(cron = "${app.commute.afternoon-cron}", zone = ZONE)
  public void sendAfternoonReport() {
    commuteReportService.sendIfOfficeDay(CommuteLeg.AFTERNOON, CommuteReportKind.SCHEDULED);
  }

  @Scheduled(cron = "${app.commute.week-cron}", zone = ZONE)
  public void sendOfficeWeek() {
    officeWeekService.sendComingWeek();
  }
}
