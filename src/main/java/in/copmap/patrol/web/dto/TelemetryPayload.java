package in.copmap.patrol.web.dto;

import in.copmap.patrol.domain.model.TelemetryEvent;
import jakarta.validation.constraints.*;
import java.time.Instant;

public record TelemetryPayload(
    @NotBlank String officerId,
    @NotBlank String patrolId,
    String assignmentId,
    @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
    @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
    @Min(0) @Max(100) int batteryPercent,
    TelemetryEvent.NetworkType networkType,
    @PositiveOrZero double accuracyMeters,
    @NotNull Instant deviceTimestamp
) {}
