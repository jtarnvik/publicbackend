package com.tarnvik.publicbackend.commuter.port.incoming.rest.dto;

import lombok.Builder;
import lombok.Value;

/** A saved report without the numbers behind it. */
@Value
@Builder
public class CommuteReportSummaryResponse {
  Long id;
  /** Epoch seconds, since the browser works out the age and the day from it. */
  long createdAt;
  String leg;
  String kind;
  String verdict;
  /** Null on a leg without a bus. */
  String busVerdict;
  String trainVerdict;
  /** False both when Pushover failed and when there was nothing new to send. */
  boolean sent;
  /** The title on the first line, then the text. */
  String message;
  /** Null until somebody has said how the trip went. */
  String feedback;
}
