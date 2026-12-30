package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

/** {@code medianDelaySeconds} is null when no delay has been measured. */
public record CommuteMetroResponse(int vehicles, int measured, Integer medianDelaySeconds) {}
