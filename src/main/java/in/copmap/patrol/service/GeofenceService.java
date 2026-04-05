package in.copmap.patrol.service;

import in.copmap.patrol.domain.model.Patrol;
import in.copmap.patrol.repository.PatrolRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class GeofenceService {

    private final PatrolRepository patrolRepository;
    private final MongoTemplate mongoTemplate;
    private final AlertService alertService;

    public void checkAndAlertIfBreached(String patrolId, String officerId,
                                        double lat, double lon, double accuracyMeters) {
        try {
            Optional<Patrol> patrolOpt = patrolRepository.findById(patrolId);
            if (patrolOpt.isEmpty()) {
                log.warn("Geofence check skipped — patrol not found: {}", patrolId);
                return;
            }

            Patrol patrol = patrolOpt.get();

            // No boundary defined = no breach detection possible
            if (patrol.getBoundary() == null) {
                return;
            }

            boolean isInside = isPointInsideBoundary(lat, lon, patrolId);

            if (!isInside) {

                if (accuracyMeters > 100.0) {
                    log.info("Possible geofence breach but GPS accuracy too low to be certain. " +
                             "officerId={} accuracy={}m — logging as warning only", officerId, accuracyMeters);
                    alertService.publishLowConfidenceBreach(patrolId, officerId, lat, lon, accuracyMeters);
                } else {
                    log.info("Geofence breach detected: officerId={} patrolId={} lat={} lon={}",
                             officerId, patrolId, lat, lon);
                    alertService.publishGeofenceBreach(patrolId, officerId, lat, lon);
                }
            }

        } catch (Exception e) {
            // Swallowed intentionally — geofence check is best-effort
            log.error("Geofence check failed for officerId={} patrolId={}: {}",
                      officerId, patrolId, e.getMessage());
        }
    }

    private boolean isPointInsideBoundary(double lat, double lon, String patrolId) {
        Query query = new Query(
            Criteria.where("_id").is(patrolId)
                .and("boundary").intersects(new GeoJsonPoint(lon, lat))  // lon, lat order for GeoJSON
        );
        return mongoTemplate.exists(query, Patrol.class);
    }
}