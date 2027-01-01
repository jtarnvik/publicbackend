package com.tarnvik.publicbackend.commuter.service;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteFeedback;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportDetails;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.model.domain.repository.SavedCommuteReportRepository;
import com.tarnvik.publicbackend.commuter.service.util.GtfsTimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Looks back at the commute reports that {@link CommuteReportService} has saved. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CommuteReportHistoryService {
  private final SavedCommuteReportRepository savedCommuteReportRepository;

  /** @param days how many calendar days to include, counting today */
  public List<SavedCommuteReport> findLatest(int days) {
    LocalDate firstDay = GtfsTimeUtil.toLocalDate(Instant.now()).minusDays(days - 1L);
    return savedCommuteReportRepository.findByCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
      GtfsTimeUtil.startOfDayInJvmTime(firstDay));
  }

  public CommuteReportDetails getDetails(Long id) {
    SavedCommuteReport saved = find(id);
    return new CommuteReportDetails(saved, readDetails(saved));
  }

  /** @param feedback null to take it back */
  @Transactional
  public void saveFeedback(Long id, CommuteFeedback feedback) {
    find(id).setFeedback(feedback);
  }

  private SavedCommuteReport find(Long id) {
    return savedCommuteReportRepository.findById(id)
      .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  /** The message is still worth showing without the numbers, so unreadable ones are only logged. */
  private static CommuteReport readDetails(SavedCommuteReport saved) {
    try {
      return saved.readDetails();
    } catch (RuntimeException e) {
      log.error("Failed to read the details of commute report {}", saved.getId(), e);
      return null;
    }
  }
}
