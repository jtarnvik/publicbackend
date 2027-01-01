package com.tarnvik.publicbackend.commuter.port.incoming.rest.mapper;

import com.tarnvik.publicbackend.commuter.model.commute.CommuteAssessment;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteDelivery;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteGap;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMetro;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReport;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteReportDetails;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteTrip;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWeather;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteWindow;
import com.tarnvik.publicbackend.commuter.model.domain.entity.SavedCommuteReport;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteAssessmentResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteDeliveryResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteGapResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteMetroResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportDetailsResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteReportSummaryResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteTripResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteWeatherResponse;
import com.tarnvik.publicbackend.commuter.port.incoming.rest.dto.CommuteWindowResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = DateConverter.class)
public interface CommuteMapper {
  @Mapping(target = "createdAt", source = "createdAt", qualifiedBy = LocalTimeFormat.class)
  CommuteReportResponse toResponse(CommuteReport report);

  @Mapping(target = "title", source = "message.title")
  @Mapping(target = "text", source = "message.text")
  CommuteDeliveryResponse toResponse(CommuteDelivery delivery);

  @Mapping(target = "createdAt", source = "createDate", qualifiedBy = EpochSeconds.class)
  CommuteReportSummaryResponse toSummaryResponse(SavedCommuteReport saved);

  CommuteReportDetailsResponse toResponse(CommuteReportDetails details);

  CommuteAssessmentResponse toResponse(CommuteAssessment assessment);

  @Mapping(target = "timetabledSeconds", source = "timetabled", qualifiedBy = DurationSeconds.class)
  @Mapping(target = "expectedSeconds", source = "expected", qualifiedBy = DurationSeconds.class)
  CommuteGapResponse toResponse(CommuteGap gap);

  @Mapping(target = "from", source = "from", qualifiedBy = LocalTimeFormat.class)
  @Mapping(target = "to", source = "to", qualifiedBy = LocalTimeFormat.class)
  CommuteWindowResponse toResponse(CommuteWindow window);

  @Mapping(target = "scheduled", source = "scheduled", qualifiedBy = LocalTimeFormat.class)
  @Mapping(target = "expected", source = "expected", qualifiedBy = LocalTimeFormat.class)
  @Mapping(target = "delaySeconds", source = "delay", qualifiedBy = DurationSeconds.class)
  CommuteTripResponse toResponse(CommuteTrip trip);

  @Mapping(target = "medianDelaySeconds", source = "medianDelay", qualifiedBy = DurationSeconds.class)
  CommuteMetroResponse toResponse(CommuteMetro metro);

  CommuteWeatherResponse toResponse(CommuteWeather weather);
}
