package in.copmap.patrol.service;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import in.copmap.patrol.domain.enums.PatrolStatus;
import in.copmap.patrol.domain.model.Assignment;
import in.copmap.patrol.domain.model.Officer;
import in.copmap.patrol.domain.model.Patrol;
import in.copmap.patrol.exception.OfficerAlreadyAssignedException;
import in.copmap.patrol.exception.PatrolNotFoundException;
import in.copmap.patrol.repository.AssignmentRepository;
import in.copmap.patrol.repository.OfficerRepository;
import in.copmap.patrol.repository.PatrolRepository;
import in.copmap.patrol.web.dto.AssignOfficerRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentService {

    private static final String LOCK_PREFIX = "lock:assign:";
    /** Max time to wait to acquire the lock. If we can't get it in 3s, something is wrong. */
    private static final long LOCK_WAIT_SECONDS = 3;
    /** Max time the lock is held. Prevents deadlock if the process dies mid-operation. */
    private static final long LOCK_LEASE_SECONDS = 10;

    private final RedissonClient redissonClient;
    private final AssignmentRepository assignmentRepository;
    private final OfficerRepository officerRepository;
    private final PatrolRepository patrolRepository;

    public Assignment assignOfficer(String patrolId, AssignOfficerRequest request, String assignedByOfficerId) {

        // Step 1: Validate patrol state before attempting to acquire the distributed lock
        Patrol patrol = patrolRepository.findById(patrolId)
            .orElseThrow(() -> new PatrolNotFoundException("Patrol not found: " + patrolId));

        if (patrol.getStatus() != PatrolStatus.PLANNED &&
            patrol.getStatus() != PatrolStatus.ACTIVE) {
            throw new IllegalStateException(
                "Cannot assign officers to a patrol in status: " + patrol.getStatus());
        }

        String officerId = request.officerId();
        String lockKey = LOCK_PREFIX + officerId;
        RLock lock = redissonClient.getLock(lockKey);

        boolean acquired = false;
        try {
            // Step 2: Attempt lock acquisition
            acquired = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);

            if (!acquired) {
                // Another thread is currently assigning this officer.
                // This can legitimately happen during heavy bandobast setup.
                log.warn("Could not acquire assignment lock for officerId={} patrolId={}",
                         officerId, patrolId);
                throw new IllegalStateException(
                    "Officer is being assigned by another operation. Please retry in a moment.");
            }

            // Step 3: Re-verify availability inside the critical section to handle race
            // conditions where the state changed between the initial read and lock acquisition
            boolean hasActiveAssignment = assignmentRepository
                .existsByOfficerIdAndStatus(officerId, Assignment.AssignmentStatus.ACTIVE);

            if (hasActiveAssignment) {
                log.info("Officer {} already has an active assignment, cannot double-assign", officerId);
                throw new OfficerAlreadyAssignedException(
                    "Officer " + officerId + " is already on active duty.");
            }

            // Validate officer belongs to same station (jurisdiction enforcement)
            Officer officer = officerRepository.findById(officerId)
                .orElseThrow(() -> new IllegalArgumentException("Officer not found: " + officerId));

            if (!officer.isActive()) {
                throw new IllegalArgumentException("Officer " + officerId + " is not active (may be on leave)");
            }

            if (!officer.getStationCode().equals(patrol.getStationCode())) {
                // Inter-station assignments are not blocked here but flagged.
                // A future compliance module can enforce this strictly.
                log.warn("Cross-station assignment: officerStation={} patrolStation={}",
                         officer.getStationCode(), patrol.getStationCode());
            }

            // Step 4: Persist assignment and trigger audit
            Assignment assignment = Assignment.builder()
                .patrolId(patrolId)
                .officerId(officerId)
                .assignedByOfficerId(assignedByOfficerId)
                .status(Assignment.AssignmentStatus.ASSIGNED)
                .role(request.role())
                .sectorId(request.sectorId())
                .assignedAt(Instant.now())
                .build();

            Assignment saved = assignmentRepository.save(assignment);
            log.info("Officer {} assigned to patrol {} by {}", officerId, patrolId, assignedByOfficerId);

            // Append to patrol audit trail (best-effort — failure here doesn't block)
            appendAuditEntry(patrol, assignedByOfficerId,
                "OFFICER_ASSIGNED", "Officer " + officerId + " assigned as " + request.role());

            return saved;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Assignment interrupted", e);
        } finally {
            // Step 5: Guarantee lock release even if the transaction rolls back or throws
            if (acquired && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    public Assignment confirmReportingForDuty(String assignmentId, String officerId) {
        Assignment assignment = assignmentRepository.findById(assignmentId)
            .orElseThrow(() -> new IllegalArgumentException("Assignment not found: " + assignmentId));

        // Security: officer can only confirm their own assignment
        if (!assignment.getOfficerId().equals(officerId)) {
            throw new SecurityException("Officer " + officerId + " cannot confirm assignment of another officer");
        }

        if (assignment.getStatus() != Assignment.AssignmentStatus.ASSIGNED) {
            throw new IllegalStateException("Assignment is already in status: " + assignment.getStatus());
        }

        assignment.setStatus(Assignment.AssignmentStatus.ACTIVE);
        assignment.setReportedAt(Instant.now());
        return assignmentRepository.save(assignment);
    }

    private void appendAuditEntry(Patrol patrol, String actorId, String action, String detail) {
        try {
            patrol.getAuditTrail().add(
                Patrol.AuditEntry.builder()
                    .actorId(actorId)
                    .action(action)
                    .detail(detail)
                    .timestamp(Instant.now())
                    .build()
            );
            patrolRepository.save(patrol);
        } catch (Exception e) {
            log.error("Failed to append audit entry for patrol {}: {}", patrol.getId(), e.getMessage());
            // Audit failure must NOT roll back the assignment
        }
    }
}