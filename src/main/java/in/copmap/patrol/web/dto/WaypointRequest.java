package in.copmap.patrol.web.dto;

import jakarta.validation.constraints.*;

public record WaypointRequest(
    @NotBlank String label,
    @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
    @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
    @Min(1) int sequenceOrder,
    int reachRadiusMeters
) {}
