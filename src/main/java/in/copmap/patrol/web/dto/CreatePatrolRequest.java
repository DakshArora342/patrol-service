package in.copmap.patrol.web.dto;

import in.copmap.patrol.domain.enums.PatrolType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;

import java.time.Instant;
import java.util.List;

public record CreatePatrolRequest(
    @NotBlank String stationCode,
    @NotNull PatrolType type,
    @NotEmpty List<WaypointRequest> waypoints,
    GeoJsonPolygon boundary,
    @NotNull Instant scheduledStart,
    @NotNull Instant scheduledEnd,
    String briefingNotes
) {}
