package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

public record CommuteGapResponse(CommuteWindowResponse window, Integer timetabledSeconds, Integer expectedSeconds) {}
