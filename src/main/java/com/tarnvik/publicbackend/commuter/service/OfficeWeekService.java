package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover.PushoverProvider;
import com.tarnvik.publicbackend.commuter.service.util.GtfsTimeUtil;
import com.tarnvik.publicbackend.commuter.service.util.OfficeWeekMessageUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * Tells which office days the calendar has for the coming week.
 * <p>
 * A week at home and a week somebody forgot to enter look the same in the calendar, and both are silent. This is what
 * tells them apart in time, and it shows once a week that the calendar can still be read.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OfficeWeekService {
  private final OfficeDayService officeDayService;
  private final PushoverProvider pushoverProvider;

  /** The coming week is the one that starts on the next Monday, so on a Monday it is not the current one. */
  public CommuteDelivery sendComingWeek() {
    LocalDate today = GtfsTimeUtil.toLocalDate(Instant.now());
    CommuteMessage message = createMessage(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)));
    boolean sent = pushoverProvider.sendOfficeWeek(message);
    log.info("Office days of the coming week, sent: {}", sent);
    return new CommuteDelivery(message, sent);
  }

  private CommuteMessage createMessage(LocalDate monday) {
    try {
      return officeDayService.checkWeek(monday)
        .map(OfficeWeekMessageUtil::toMessage)
        .orElseGet(OfficeWeekMessageUtil::unreadableMessage);
    } catch (RuntimeException e) {
      // The type only, since a message could contain the link to the calendar, which works as a password.
      log.error("Failed to find the office days of the coming week: {}", e.getClass().getSimpleName());
      return OfficeWeekMessageUtil.unreadableMessage();
    }
  }
}
