package com.tarnvik.publicbackend.commuter.port.incoming.rest;

import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteFeedbackRequest;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportDetailsResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportSummaryResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.mapper.CommuteMapper;
import com.tarnvik.publicbackend.commuter.service.CommuteReportHistoryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The reports that have been made, sent or not. {@link CommuteController} makes new ones. */
@RestController
@RequestMapping("/api/admin/commute/reports")
@RequiredArgsConstructor
public class CommuteReportHistoryController {
  private final CommuteReportHistoryService commuteReportHistoryService;
  private final CommuteMapper commuteMapper;

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<List<CommuteReportSummaryResponse>> getReports(
    @RequestParam(defaultValue = "10") @Min(1) @Max(365) int days) {
    return ResponseEntity.ok(commuteReportHistoryService.findLatest(days).stream()
      .map(commuteMapper::toSummaryResponse)
      .toList());
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<CommuteReportDetailsResponse> getReport(@PathVariable Long id) {
    return ResponseEntity.ok(commuteMapper.toResponse(commuteReportHistoryService.getDetails(id)));
  }

  @PutMapping("/{id}/feedback")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<Void> saveFeedback(@PathVariable Long id, @RequestBody CommuteFeedbackRequest request) {
    commuteReportHistoryService.saveFeedback(id, request.feedback());
    return ResponseEntity.ok().build();
  }
}
