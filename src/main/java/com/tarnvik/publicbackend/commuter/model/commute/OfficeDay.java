package com.tarnvik.publicbackend.commuter.model.commute;

/** What the calendar says about a day. */
public enum OfficeDay {
  YES,
  NO,
  /** The calendar could not be read. Never to be taken for a no. */
  UNKNOWN
}
