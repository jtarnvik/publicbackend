package com.tarnvik.publicbackend.commuter.model.domain.repository;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SavedCommuteReportRepository extends JpaRepository<SavedCommuteReport, Long> {
  /** The latest report that reached the phone, leaving out one kind. */
  Optional<SavedCommuteReport> findFirstByLegAndSentTrueAndKindNotAndCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(
    CommuteLeg leg, CommuteReportKind ignoredKind, LocalDateTime earliest);

  List<SavedCommuteReport> findByCreateDateGreaterThanEqualOrderByCreateDateDescIdDesc(LocalDateTime earliest);
}
