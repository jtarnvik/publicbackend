package com.tarnvik.publicbackend.commuter.model.domain.repository;

import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SavedCommuteReportRepository extends JpaRepository<SavedCommuteReport, Long> {
}
