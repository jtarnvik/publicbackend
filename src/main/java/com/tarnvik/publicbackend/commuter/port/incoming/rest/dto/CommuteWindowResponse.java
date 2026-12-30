package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

/** Local times, {@code HH:mm:ss}. */
public record CommuteWindowResponse(String from, String to) {}
