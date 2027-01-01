package com.tarnvik.publicbackend.commuter.port.incoming.scheduled;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.service.CommuteReportService;
import com.tarnvik.publicbackend.commuter.service.OfficeWeekService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class CommuteReportJobTest {
  private final CommuteReportService service = mock(CommuteReportService.class);
  private final OfficeWeekService officeWeekService = mock(OfficeWeekService.class);

  /** Reads the real application.properties, so it is the defaults in there that are tested. */
  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
    .withInitializer(new ConfigDataApplicationContextInitializer())
    .withUserConfiguration(SchedulingConfiguration.class)
    .withBean(CommuteReportService.class, () -> service)
    .withBean(OfficeWeekService.class, () -> officeWeekService)
    .withBean(CommuteReportJob.class);

  @Configuration
  @EnableScheduling
  static class SchedulingConfiguration {}

  @Test
  void nothingIsScheduledByDefault() {
    contextRunner.run(context ->
      assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()).isEmpty());
  }

  @Test
  void theEnvironmentTurnsTheSchedulesOn() {
    contextRunner
      .withPropertyValues(
        "COMMUTE_MORNING_CRON=0 1 8 * * MON-FRI", "COMMUTE_RECHECK_CRON=0 2 8 * * MON-FRI", "COMMUTE_AFTERNOON_CRON=-",
        "COMMUTE_WEEK_CRON=0 0 12 * * SUN")
      .run(context -> assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks())
        .extracting(ScheduledTask::getTask)
        .extracting(task -> ((CronTask) task).getExpression())
        .containsExactlyInAnyOrder("0 1 8 * * MON-FRI", "0 2 8 * * MON-FRI", "0 0 12 * * SUN"));
  }

  @Test
  void eachScheduleAsksForItsOwnReport() {
    CommuteReportJob job = new CommuteReportJob(service, officeWeekService);

    job.sendMorningReport();
    job.recheckMorningReport();
    job.sendAfternoonReport();
    job.sendOfficeWeek();

    verify(service).sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.SCHEDULED);
    verify(service).sendIfOfficeDay(CommuteLeg.MORNING, CommuteReportKind.RECHECK);
    verify(service).sendIfOfficeDay(CommuteLeg.AFTERNOON, CommuteReportKind.SCHEDULED);
    verify(officeWeekService).sendComingWeek();
    verifyNoMoreInteractions(service, officeWeekService);
  }
}
