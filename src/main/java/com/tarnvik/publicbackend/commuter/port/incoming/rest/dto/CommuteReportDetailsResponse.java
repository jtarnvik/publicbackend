package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

/** {@code report} has the same form as a fresh report. It is null when the saved numbers can no longer be read. */
public record CommuteReportDetailsResponse(CommuteReportSummaryResponse summary, CommuteReportResponse report) {}
