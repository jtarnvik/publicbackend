package com.tarnvik.publicbackend.commuter.model.commute;

/** What caused a report to be made. */
public enum CommuteReportKind {
  /** The ordinary report before a leg. */
  SCHEDULED,
  /** The later check, which is sent only when it has something new to say. */
  RECHECK,
  /** Asked for by hand. */
  MANUAL
}
