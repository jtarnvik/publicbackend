package com.tarnvik.publicbackend.commuter.model.domain.entity;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteFeedback;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteLeg;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportKind;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteVerdict;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.TableGenerator;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

/** A {@link CommuteReport} as it was made and worded at the time. */
@Entity
@Table(name = "commute_report")
@Getter
@Setter
public class SavedCommuteReport {
  /** Lenient when reading, since old rows were written by older versions of the report. */
  private static final ObjectMapper MAPPER = JsonMapper.builder()
    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
    .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
    .enable(EnumFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
    .build();

  @TableGenerator(name = "id_generator_commute_report", table = "id_gen", pkColumnName = "gen_name", valueColumnName = "gen_value",
    pkColumnValue = "commute_report_gen", initialValue = 10000, allocationSize = 1)
  @GeneratedValue(strategy = GenerationType.TABLE, generator = "id_generator_commute_report")
  @Column(name = "id")
  @Id
  private Long id;

  @Enumerated(EnumType.STRING)
  @Column(name = "leg", nullable = false, length = 20)
  private CommuteLeg leg;

  @Enumerated(EnumType.STRING)
  @Column(name = "kind", nullable = false, length = 20)
  private CommuteReportKind kind;

  @Enumerated(EnumType.STRING)
  @Column(name = "verdict", nullable = false, length = 20)
  private CommuteVerdict verdict;

  /** Null on a leg without a bus. */
  @Enumerated(EnumType.STRING)
  @Column(name = "bus_verdict", length = 20)
  private CommuteVerdict busVerdict;

  @Enumerated(EnumType.STRING)
  @Column(name = "train_verdict", nullable = false, length = 20)
  private CommuteVerdict trainVerdict;

  /** Whether Pushover accepted it. False both when that failed and when there was no reason to send it. */
  @Column(name = "sent", nullable = false)
  private boolean sent;

  /** The title on the first line, then the text. */
  @Column(name = "message", nullable = false, columnDefinition = "CLOB")
  private String message;

  /** The whole {@link CommuteReport} as JSON, with every trip and gap. */
  @Column(name = "details", nullable = false, columnDefinition = "CLOB")
  private String details;

  /** Null until somebody has said how the trip went. */
  @Enumerated(EnumType.STRING)
  @Column(name = "feedback", length = 20)
  private CommuteFeedback feedback;

  @CreationTimestamp
  @Column(name = "create_date", nullable = false, updatable = false)
  private LocalDateTime createDate;

  @UpdateTimestamp
  @Column(name = "latest_update")
  private LocalDateTime latestUpdate;

  public static SavedCommuteReport from(CommuteReport report, CommuteReportKind kind, CommuteMessage message, boolean sent) {
    SavedCommuteReport saved = new SavedCommuteReport();
    saved.setLeg(report.getLeg());
    saved.setKind(kind);
    saved.setVerdict(report.getVerdict());
    saved.setBusVerdict(report.getBus() == null ? null : report.getBus().getVerdict());
    saved.setTrainVerdict(report.getTrain().getVerdict());
    saved.setSent(sent);
    saved.setMessage(message.title() + "\n" + message.text());
    saved.setDetails(MAPPER.writeValueAsString(report));
    return saved;
  }

  /**
   * The report as it was made. What has been added to it since is missing, and what has been removed is ignored.
   *
   * @throws JacksonException if the details can't be read at all
   */
  public CommuteReport readDetails() {
    return MAPPER.readValue(details, CommuteReport.class);
  }
}
