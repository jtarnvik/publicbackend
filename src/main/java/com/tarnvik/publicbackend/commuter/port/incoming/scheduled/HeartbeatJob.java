package com.tarnvik.publicbackend.commuter.port.incoming.scheduled;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Logs one fixed line, {@code Heartbeat}, every 15 minutes, so that a quiet backend can be told apart from a dead
 * or stuck one in Grafana (observability plan in the scripts repo, decision 7).
 *
 * <p>It goes through the normal logger and the FILE appender on purpose: the line then proves the whole chain,
 * app → log file → Alloy → Loki, and that the scheduler still gets a thread. Its text must stay exactly
 * {@code Heartbeat}; the Health dashboard and the alert rules match on it. The first one is logged at startup.
 */
@Component
@Slf4j
public class HeartbeatJob {
  @Scheduled(fixedRate = 15, timeUnit = TimeUnit.MINUTES)
  public void heartbeat() {
    log.info("Heartbeat");
  }
}
