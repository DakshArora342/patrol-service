package in.copmap.patrol.web.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import in.copmap.patrol.service.TelemetryService;
import in.copmap.patrol.service.TelemetryService.OfflineSyncResult;
import in.copmap.patrol.web.dto.OfflineSyncBatch;
import in.copmap.patrol.web.dto.TelemetryPayload;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api/telemetry")
@RequiredArgsConstructor
public class TelemetryController {

    private final TelemetryService telemetryService;

    @PostMapping
    public ResponseEntity<?> ingestLivePing(
            @Valid @RequestBody TelemetryPayload payload,
            @RequestHeader("X-Officer-Id") String officerId) {

        // Ensure payload officer matches authenticated officer
        // (defensive check — gateway should already enforce this)
        if (!officerId.equals(payload.officerId())) {
            return ResponseEntity.status(403)
                .body(errorBody("Authenticated officer does not match payload"));
        }

        var event = telemetryService.processLive(payload);
        return ResponseEntity.ok().body(new PingResponse(event.getId(), "received"));
    }

    @PostMapping("/sync")
    public ResponseEntity<?> syncOfflineBatch(
            @Valid @RequestBody OfflineSyncBatch batch,
            @RequestHeader("X-Officer-Id") String officerId) {

        log.info("Offline sync initiated: officerId={} eventCount={}", officerId, batch.events().size());
        OfflineSyncResult result = telemetryService.processOfflineBatch(batch, officerId);

        return ResponseEntity.ok(new SyncResponse(
            result.total(),
            result.saved(),
            result.skippedTimestamps().size(),
            "Sync complete"
        ));
    }

    // ── Response records ──────────────────────────────────────────────────────

    record PingResponse(String eventId, String status) {}

    record SyncResponse(int total, int saved, int duplicates, String message) {}

    private record ErrorBody(String error) {}
    private Object errorBody(String msg) { return new ErrorBody(msg); }
}