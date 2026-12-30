package com.tarnvik.publicbackend.commuter.port.incoming.rest;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.mapper.CommuteMapper;
import com.tarnvik.publicbackend.commuter.service.CommuteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CommuteController {
  private final CommuteService commuteService;
  private final CommuteMapper commuteMapper;

  @GetMapping("/api/admin/commute")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<CommuteReportResponse> getReport(@RequestParam CommuteLeg leg) {
    return ResponseEntity.ok(commuteMapper.toResponse(commuteService.createReport(leg)));
  }
}
