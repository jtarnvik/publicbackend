package com.tarnvik.publicbackend.commuter.model.commute;

/**
 * How the trip turned out compared with the report. Not just right or wrong, since the direction is what says which
 * way a limit in the rules should move.
 */
public enum CommuteFeedback {
  AS_EXPECTED,
  BETTER,
  WORSE
}
