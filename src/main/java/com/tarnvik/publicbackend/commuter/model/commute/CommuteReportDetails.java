package com.tarnvik.publicbackend.commuter.model.commute;

import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;

/** A saved report with its numbers unpacked. {@code report} is null when they can no longer be read. */
public record CommuteReportDetails(SavedCommuteReport summary, CommuteReport report) {}
