package in.copmap.patrol.service;

import java.time.Instant;
import java.util.List;

import org.redisson.api.RGeo;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import in.copmap.patrol.domain.enums.PatrolStatus;
import in.copmap.patrol.domain.model.Assignment;
import in.copmap.patrol.domain.model.Patrol;
import in.copmap.patrol.exception.PatrolNotFoundException;
import in.copmap.patrol.repository.AssignmentRepository;
import in.copmap.patrol.repository.PatrolRepository;
import in.copmap.patrol.web.dto.CreatePatrolRequest;
import in.copmap.patrol.web.dto.VehicleCheckRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class PatrolService {

    private static final String GEO_KEY_PREFIX = "geo:patrol:";

    private final PatrolRepository patrolRepository;
    private final AssignmentRepository assignmentRepository;
    private final RedissonClient redissonClient;

    public Patrol createPatrol(CreatePatrolRequest request, String createdByOfficerId) {
        Patrol patrol = Patrol.builder()
            .stationCode(request.stationCode())
            .type(request.type())
            .status(PatrolStatus.PLANNED)
            .plannedByOfficerId(createdByOfficerId)
            .route(request.waypoints().stream()
                .map(w -> Patrol.Waypoint.builder()
                    .waypointId(java.util.UUID.randomUUID().toString())
                    .label(w.label())
                    .latitude(w.latitude())
                    .longitude(w.longitude())
                    .sequenceOrder(w.sequenceOrder())
                    .reachRadiusMeters(w.reachRadiusMeters() > 0 ? w.reachRadiusMeters() : 50)
                    .build())
                .toList())
            .boundary(request.boundary())
            .scheduledStart(request.scheduledStart())
            .scheduledEnd(request.scheduledEnd())
            .briefingNotes(request.briefingNotes())
            .build();

        patrol.getAuditTrail().add(Patrol.AuditEntry.builder()
            .actorId(createdByOfficerId)
            .action("PATROL_CREATED")
            .detail("Patrol plan created for station: " + request.stationCode())
            .timestamp(Instant.now())
            .build());

        return patrolRepository.save(patrol);
    }

    public Patrol startPatrol(String patrolId, String officerId) {
        Patrol patrol = getOrThrow(patrolId);

        if (patrol.getStatus() != PatrolStatus.PLANNED) {
            throw new IllegalStateException("Patrol can only be started from PLANNED state. Current: " + patrol.getStatus());
        }

        patrol.setStatus(PatrolStatus.ACTIVE);
        patrol.setActualStart(Instant.now());
        patrol.getAuditTrail().add(Patrol.AuditEntry.builder()
            .actorId(officerId)
            .action("PATROL_STARTED")
            .detail("Patrol deployment ordered")
            .timestamp(Instant.now())
            .build());

        log.info("Patrol started: id={} by={}", patrolId, officerId);
        return patrolRepository.save(patrol);
    }

    public Patrol closePatrol(String patrolId, String officerId, String note) {
        Patrol patrol = getOrThrow(patrolId);

        if (patrol.getStatus() == PatrolStatus.CLOSED || patrol.getStatus() == PatrolStatus.ABORTED) {
            throw new IllegalStateException("Patrol is already in terminal state: " + patrol.getStatus());
        }

        patrol.setStatus(PatrolStatus.CLOSED);
        patrol.setActualEnd(Instant.now());
        patrol.getAuditTrail().add(Patrol.AuditEntry.builder()
            .actorId(officerId)
            .action("PATROL_CLOSED")
            .detail(note != null ? note : "Patrol closed normally")
            .timestamp(Instant.now())
            .build());

        // Relieve all active assignments
        assignmentRepository.findByPatrolIdAndStatus(patrolId, Assignment.AssignmentStatus.ACTIVE)
            .forEach(assignment -> {
                assignment.setStatus(Assignment.AssignmentStatus.RELIEVED);
                assignment.setRelievedAt(Instant.now());
                assignment.setStatusNote("Patrol closed");
                assignmentRepository.save(assignment);
            });

        // Clean up Redis GEO state — no longer needed
        try {
            RGeo<String> geo = redissonClient.getGeo(GEO_KEY_PREFIX + patrolId);
            geo.delete();
            log.debug("Redis GEO state cleaned up for patrol: {}", patrolId);
        } catch (Exception e) {
            log.warn("Failed to clean Redis GEO for closed patrol {}: {}", patrolId, e.getMessage());
            // Not fatal — Redis TTL or manual cleanup will handle it
        }

        log.info("Patrol closed: id={} by={}", patrolId, officerId);
        return patrolRepository.save(patrol);
    }

    public Patrol findById(String patrolId) {
        return getOrThrow(patrolId);
    }

    public List<Patrol> findByStationAndStatus(String stationCode, String status) {
        PatrolStatus patrolStatus = PatrolStatus.valueOf(status.toUpperCase());
        return patrolRepository.findByStationCodeAndStatus(stationCode, patrolStatus);
    }

    private Patrol getOrThrow(String patrolId) {
        return patrolRepository.findById(patrolId)
            .orElseThrow(() -> new PatrolNotFoundException("Patrol not found: " + patrolId));
    }

    public Patrol logVehicleCheck(String patrolId, VehicleCheckRequest request, String officerId) {
        Patrol patrol = getOrThrow(patrolId);

        if (patrol.getStatus() != PatrolStatus.ACTIVE) {
            throw new IllegalStateException("Cannot log vehicles unless operation is ACTIVE.");
        }

        String checkDetail = String.format("Vehicle Checked: %s (%s). Suspicious: %b. Notes: %s",
            request.vehicleNumber(), request.vehicleType(), request.isSuspicious(), request.notes());

        patrol.getAuditTrail().add(Patrol.AuditEntry.builder()
            .actorId(officerId)
            .action("VEHICLE_CHECKED")
            .detail(checkDetail)
            .timestamp(Instant.now())
            .build());

        log.info("Vehicle check logged for patrol={} by officer={} vehicle={}",
                 patrolId, officerId, request.vehicleNumber());

        return patrolRepository.save(patrol);
    }

}