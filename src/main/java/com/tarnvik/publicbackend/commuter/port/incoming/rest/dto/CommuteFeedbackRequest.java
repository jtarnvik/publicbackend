package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteFeedback;

/** Null takes the feedback back. */
public record CommuteFeedbackRequest(CommuteFeedback feedback) {}
