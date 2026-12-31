package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

/** {@code sent} is whether Pushover accepted the message, not whether it reached the phone. */
public record CommuteDeliveryResponse(boolean sent, String title, String text) {}
