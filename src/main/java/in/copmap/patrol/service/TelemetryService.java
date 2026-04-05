package in.copmap.patrol.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.redisson.api.GeoEntry;
import org.redisson.api.RGeo;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import in.copmap.patrol.domain.model.TelemetryEvent;
import in.copmap.patrol.repository.TelemetryRepository;
import in.copmap.patrol.web.dto.OfflineSyncBatch;
import in.copmap.patrol.web.dto.TelemetryPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class TelemetryService {

    /** If an officer's last ping was more than this threshold ago, we skip live alerts for their sync */
    private static final Duration STALE_THRESHOLD = Duration.ofMinutes(30);

    /** Presence key TTL — if no ping within this window, officer appears offline to commanders */
    private static final Duration PRESENCE_TTL = Duration.ofSeconds(90);

    private static final String GEO_KEY_PREFIX = "geo:patrol:";
    private static final String PRESENCE_KEY_PREFIX = "presence:officer:";

    private final RedissonClient redissonClient;
    private final RedisTemplate<String, String> redisTemplate;
    private final TelemetryRepository telemetryRepository;
    private final GeofenceService geofenceService;

    public TelemetryEvent processLive(TelemetryPayload payload) {
        validateCoordinates(payload.latitude(), payload.longitude());

        // LWW (Last Write Wins): Update live position.
        // Redis write failures are ignored downstream to ensure
        // MongoDB persistence isn't blocked by cache unavailability.
        updateRedisGeo(payload.patrolId(), payload.officerId(),
                       payload.latitude(), payload.longitude());

        // Step 3: Refresh presence — this extends the TTL on every ping
        refreshPresence(payload.officerId());

        // Step 4: Geofence check — only for live events, not offline sync
        // We pass the accuracy so the geofence checker can apply a buffer
        // when GPS accuracy is poor (e.g., 80m fix in a market area)
        geofenceService.checkAndAlertIfBreached(
            payload.patrolId(), payload.officerId(),
            payload.latitude(), payload.longitude(),
            payload.accuracyMeters()
        );

        // Step 5: Persist for audit trail
        TelemetryEvent event = TelemetryEvent.builder()
            .officerId(payload.officerId())
            .patrolId(payload.patrolId())
            .assignmentId(payload.assignmentId())
            .latitude(payload.latitude())
            .longitude(payload.longitude())
            .batteryPercent(payload.batteryPercent())
            .networkType(payload.networkType())
            .accuracyMeters(payload.accuracyMeters())
            .deviceTimestamp(payload.deviceTimestamp())
            .serverReceivedAt(Instant.now())
            .offlineSynced(false)
            .build();

        return telemetryRepository.save(event);
    }

    public OfflineSyncResult processOfflineBatch(OfflineSyncBatch batch, String officerId) {

        List<TelemetryPayload> events = batch.events();
        if (events == null || events.isEmpty()) {
            return new OfflineSyncResult(0, 0, List.of());
        }

        // Sort by deviceTimestamp ascending — process in chronological order
        // This matters for waypoint completion recording
        List<TelemetryPayload> ordered = events.stream()
            .sorted(Comparator.comparing(TelemetryPayload::deviceTimestamp))
            .toList();

        // Validate all events belong to the authenticated officer
        List<TelemetryPayload> invalid = ordered.stream()
            .filter(e -> !officerId.equals(e.officerId()))
            .toList();

        if (!invalid.isEmpty()) {
            log.warn("Offline batch contains events for other officers — rejected. officerId={} batchSize={}",
                     officerId, events.size());
            throw new SecurityException("Offline batch contains events not belonging to the authenticated officer");
        }

        // Prevent duplicate syncs from mobile client retries.
        // Using the composite (officerId + deviceTimestamp) avoids
        // a heavy unique index on the telemetry collection.
        List<TelemetryEvent> toSave = new ArrayList<>();
        List<String> skipped = new ArrayList<>();

        for (TelemetryPayload event : ordered) {
            validateCoordinates(event.latitude(), event.longitude());

            boolean exists = telemetryRepository.existsByOfficerIdAndDeviceTimestamp(
                officerId, event.deviceTimestamp());

            if (exists) {
                // Duplicate — this event was already synced (perhaps from a partial batch retry)
                skipped.add(event.deviceTimestamp().toString());
                continue;
            }

            TelemetryEvent telemetry = TelemetryEvent.builder()
                .officerId(officerId)
                .patrolId(event.patrolId())
                .assignmentId(event.assignmentId())
                .latitude(event.latitude())
                .longitude(event.longitude())
                .batteryPercent(event.batteryPercent())
                .networkType(event.networkType())
                .accuracyMeters(event.accuracyMeters())
                .deviceTimestamp(event.deviceTimestamp())
                .serverReceivedAt(Instant.now())
                .offlineSynced(true)   // critical flag — prevents stale alert triggers
                .build();

            toSave.add(telemetry);
        }

        // Batch insert to MongoDB
        List<TelemetryEvent> saved = telemetryRepository.saveAll(toSave);

        // Rehydrate cache: Only apply the tail end of the batch to Redis.
        // Intermediate positions belong in cold storage, not the live dashboard.
        if (!toSave.isEmpty()) {
            TelemetryPayload latest = ordered.get(ordered.size() - 1);
            Instant latestDeviceTime = latest.deviceTimestamp();
            Instant now = Instant.now();

            // Only update Redis live position if the sync isn't too stale.
            // If an officer comes back online after 6 hours, their last
            // known position in Redis is from 6h ago — which is fine to update.
            // But we don't update presence TTL with old data.
            boolean isStaleBeyondThreshold = Duration.between(latestDeviceTime, now).compareTo(STALE_THRESHOLD) > 0;

            updateRedisGeo(latest.patrolId(), officerId, latest.latitude(), latest.longitude());

            if (!isStaleBeyondThreshold) {
                // Only mark as online if the data is recent enough
                refreshPresence(officerId);
            } else {
                log.debug("Stale batch sync from officerId={}, not refreshing presence. " +
                          "Latest event was {}m ago", officerId,
                          Duration.between(latestDeviceTime, now).toMinutes());
            }
        }

        log.info("Offline sync complete: officerId={} saved={} skipped={}",
                 officerId, saved.size(), skipped.size());

        return new OfflineSyncResult(events.size(), saved.size(), skipped);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private void updateRedisGeo(String patrolId, String officerId, double lat, double lon) {
        try {
            RGeo<String> geo = redissonClient.getGeo(GEO_KEY_PREFIX + patrolId);
            geo.add(new GeoEntry(lon, lat, officerId));  // Redis GEO: lon first, then lat
        } catch (Exception e) {
            // Redis write failure should not fail the telemetry ingestion.
            // The MongoDB record is the source of truth; Redis is a speed cache.
            log.error("Redis GEO update failed for officerId={} patrolId={}: {}",
                      officerId, patrolId, e.getMessage());
        }
    }

    private void refreshPresence(String officerId) {
        try {
            redisTemplate.opsForValue().set(
                PRESENCE_KEY_PREFIX + officerId,
                "1",
                PRESENCE_TTL
            );
        } catch (Exception e) {
            log.error("Presence refresh failed for officerId={}: {}", officerId, e.getMessage());
        }
    }

    private void validateCoordinates(double lat, double lon) {
        if (lat == 0.0 && lon == 0.0) {
            throw new IllegalArgumentException(
                "Invalid coordinates (0,0) — likely a GPS fix failure on device");
        }
        if (lat < 6.0 || lat > 38.0 || lon < 67.0 || lon > 98.0) {
            throw new IllegalArgumentException(
                String.format("Coordinates out of India bounds: lat=%.4f lon=%.4f", lat, lon));
        }
    }

    /** Result summary returned after processing an offline batch. */
    public record OfflineSyncResult(int total, int saved, List<String> skippedTimestamps) {}
}