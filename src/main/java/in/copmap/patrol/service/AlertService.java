package in.copmap.patrol.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlertService {

    private final ApplicationEventPublisher eventPublisher;

    public void publishGeofenceBreach(String patrolId, String officerId, double lat, double lon) {
        GeofenceBreachEvent event = new GeofenceBreachEvent(
            patrolId, officerId, lat, lon, false, Instant.now()
        );
        log.warn("GEOFENCE_BREACH patrolId={} officerId={}", patrolId, officerId);
        eventPublisher.publishEvent(event);
    }

    public void publishLowConfidenceBreach(String patrolId, String officerId,
                                            double lat, double lon, double accuracyMeters) {
        GeofenceBreachEvent event = new GeofenceBreachEvent(
            patrolId, officerId, lat, lon, true, Instant.now()
        );
        log.info("LOW_CONFIDENCE_BREACH patrolId={} officerId={} accuracy={}m",
                 patrolId, officerId, accuracyMeters);
        eventPublisher.publishEvent(event);
    }

    /** Event payload for geofence breach — consumed by notification listeners. */
    public record GeofenceBreachEvent(
        String patrolId,
        String officerId,
        double latitude,
        double longitude,
        boolean lowConfidence,
        Instant occurredAt
    ) {}
}