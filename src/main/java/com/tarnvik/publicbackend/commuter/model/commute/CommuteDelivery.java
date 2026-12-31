package com.tarnvik.publicbackend.commuter.model.commute;

/**
 * What became of a report.
 *
 * @param sent whether Pushover accepted it, which is not the same as it having reached the phone
 */
public record CommuteDelivery(CommuteMessage message, boolean sent) {}
