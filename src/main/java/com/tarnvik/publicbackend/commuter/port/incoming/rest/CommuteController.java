package com.tarnvik.publicbackend.commuter.port.incoming.rest;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteDeliveryResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.mapper.CommuteMapper;
import com.tarnvik.publicbackend.commuter.service.CommuteReportService;
import com.tarnvik.publicbackend.commuter.service.CommuteService;
import com.tarnvik.publicbackend.commuter.service.OfficeWeekService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CommuteController {
  private final CommuteService commuteService;
  private final CommuteReportService commuteReportService;
  private final OfficeWeekService officeWeekService;
  private final CommuteMapper commuteMapper;

  @GetMapping("/api/admin/commute")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<CommuteReportResponse> getReport(@RequestParam CommuteLeg leg) {
    return ResponseEntity.ok(commuteMapper.toResponse(commuteService.createReport(leg)));
  }

  /** Always OK, also when nothing was sent: the answer says which, and holds the message either way. */
  @PostMapping("/api/admin/commute/send")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<CommuteDeliveryResponse> sendReport(@RequestParam CommuteLeg leg) {
    return ResponseEntity.ok(commuteMapper.toResponse(commuteReportService.send(leg, CommuteReportKind.MANUAL)));
  }

  /** The same push as the weekly one, now. */
  @PostMapping("/api/admin/commute/office-days/send")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<CommuteDeliveryResponse> sendOfficeWeek() {
    return ResponseEntity.ok(commuteMapper.toResponse(officeWeekService.sendComingWeek()));
  }
}
