package in.copmap.patrol.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record OfflineSyncBatch(
    @NotNull @Size(min = 1, max = 500) List<TelemetryPayload> events
) {}
