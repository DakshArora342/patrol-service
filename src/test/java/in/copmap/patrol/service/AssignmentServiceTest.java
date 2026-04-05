package in.copmap.patrol.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import in.copmap.patrol.domain.enums.OfficerRank;
import in.copmap.patrol.domain.enums.PatrolStatus;
import in.copmap.patrol.domain.enums.PatrolType;
import in.copmap.patrol.domain.model.Assignment;
import in.copmap.patrol.domain.model.Officer;
import in.copmap.patrol.domain.model.Patrol;
import in.copmap.patrol.exception.OfficerAlreadyAssignedException;
import in.copmap.patrol.exception.PatrolNotFoundException;
import in.copmap.patrol.repository.AssignmentRepository;
import in.copmap.patrol.repository.OfficerRepository;
import in.copmap.patrol.repository.PatrolRepository;
import in.copmap.patrol.web.dto.AssignOfficerRequest;

@ExtendWith(MockitoExtension.class)
class AssignmentServiceTest {

    @Mock PatrolRepository patrolRepository;
    @Mock AssignmentRepository assignmentRepository;
    @Mock OfficerRepository officerRepository;
    @Mock RedissonClient redissonClient;
    @Mock RLock rLock;

    @InjectMocks AssignmentService assignmentService;

    private Patrol mockPatrol;
    private Officer mockOfficer;
    private AssignOfficerRequest validRequest;

    @BeforeEach
    void setUp() {
        mockPatrol = Patrol.builder()
            .id("patrol-001")
            .stationCode("FAR-SADAR")
            .type(PatrolType.FOOT_PATROL)
            .status(PatrolStatus.PLANNED)
            .plannedByOfficerId("sho-001")
            .build();

        mockOfficer = Officer.builder()
            .id("officer-sharma")
            .badgeNumber("HR/FAR/1234")
            .name("Constable Ramesh Sharma")
            .rank(OfficerRank.CONSTABLE)
            .stationCode("FAR-SADAR")
            .active(true)
            .build();

        validRequest = new AssignOfficerRequest("officer-sharma", "FIELD_OFFICER", null);
    }

    @Test
    @DisplayName("Happy path: officer is successfully assigned to a PLANNED patrol")
    void assignOfficer_success() throws Exception {
        // Given
        given(patrolRepository.findById("patrol-001")).willReturn(Optional.of(mockPatrol));
        given(redissonClient.getLock("lock:assign:officer-sharma")).willReturn(rLock);
        given(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).willReturn(true);
        given(rLock.isHeldByCurrentThread()).willReturn(true);
        given(assignmentRepository.existsByOfficerIdAndStatus(
            "officer-sharma", Assignment.AssignmentStatus.ACTIVE)).willReturn(false);
        given(officerRepository.findById("officer-sharma")).willReturn(Optional.of(mockOfficer));

        Assignment expectedAssignment = Assignment.builder()
            .id("assign-001")
            .patrolId("patrol-001")
            .officerId("officer-sharma")
            .status(Assignment.AssignmentStatus.ASSIGNED)
            .build();
        given(assignmentRepository.save(any(Assignment.class))).willReturn(expectedAssignment);
        given(patrolRepository.save(any(Patrol.class))).willReturn(mockPatrol);

        // When
        Assignment result = assignmentService.assignOfficer("patrol-001", validRequest, "sho-001");

        // Then
        assertThat(result.getPatrolId()).isEqualTo("patrol-001");
        assertThat(result.getOfficerId()).isEqualTo("officer-sharma");
        then(rLock).should().unlock();  // lock MUST be released
    }

    @Test
    @DisplayName("Rejects assignment when officer already has an ACTIVE assignment")
    void assignOfficer_throwsWhenAlreadyActive() throws Exception {
        // Given
        given(patrolRepository.findById("patrol-001")).willReturn(Optional.of(mockPatrol));
        given(redissonClient.getLock(anyString())).willReturn(rLock);
        given(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).willReturn(true);
        given(rLock.isHeldByCurrentThread()).willReturn(true);

        // Officer is already on active duty
        given(assignmentRepository.existsByOfficerIdAndStatus(
            "officer-sharma", Assignment.AssignmentStatus.ACTIVE)).willReturn(true);

        // When / Then
        assertThatThrownBy(() ->
            assignmentService.assignOfficer("patrol-001", validRequest, "sho-001")
        ).isInstanceOf(OfficerAlreadyAssignedException.class)
         .hasMessageContaining("already on active duty");

        // CRITICAL: lock must still be released even when exception is thrown
        then(rLock).should().unlock();
    }

    @Test
    @DisplayName("Throws PatrolNotFoundException for unknown patrol ID")
    void assignOfficer_throwsForUnknownPatrol() {
        // Given
        given(patrolRepository.findById("unknown")).willReturn(Optional.empty());

        // When / Then
        assertThatThrownBy(() ->
            assignmentService.assignOfficer("unknown", validRequest, "sho-001")
        ).isInstanceOf(PatrolNotFoundException.class);

        // Lock should NOT even be acquired if patrol doesn't exist
        then(redissonClient).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("Throws IllegalStateException if patrol is already CLOSED")
    void assignOfficer_throwsForClosedPatrol() {
        // Given
        Patrol closedPatrol = Patrol.builder()
            .id("patrol-001")
            .status(PatrolStatus.CLOSED)
            .stationCode("FAR-SADAR")
            .build();
        given(patrolRepository.findById("patrol-001")).willReturn(Optional.of(closedPatrol));

        // When / Then
        assertThatThrownBy(() ->
            assignmentService.assignOfficer("patrol-001", validRequest, "sho-001")
        ).isInstanceOf(IllegalStateException.class)
         .hasMessageContaining("CLOSED");
    }

    @Test
    @DisplayName("Throws IllegalStateException when Redlock cannot be acquired (system busy)")
    void assignOfficer_throwsWhenLockNotAcquired() throws Exception {
        // Given
        given(patrolRepository.findById("patrol-001")).willReturn(Optional.of(mockPatrol));
        given(redissonClient.getLock(anyString())).willReturn(rLock);
        // Simulate another thread holding the lock
        given(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).willReturn(false);

        // When / Then
        assertThatThrownBy(() ->
            assignmentService.assignOfficer("patrol-001", validRequest, "sho-001")
        ).isInstanceOf(IllegalStateException.class)
         .hasMessageContaining("retry");

        // Since lock was never acquired, unlock should NOT be called
        then(rLock).should(never()).unlock();
    }

    @Test
    @DisplayName("Rejects assignment of inactive officer (on leave / suspended)")
    void assignOfficer_throwsForInactiveOfficer() throws Exception {
        // Given
        given(patrolRepository.findById("patrol-001")).willReturn(Optional.of(mockPatrol));
        given(redissonClient.getLock(anyString())).willReturn(rLock);
        given(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).willReturn(true);
        given(rLock.isHeldByCurrentThread()).willReturn(true);
        given(assignmentRepository.existsByOfficerIdAndStatus(any(), any())).willReturn(false);

        // Officer is on leave
        Officer inactiveOfficer = Officer.builder()
            .id("officer-sharma")
            .active(false)
            .stationCode("FAR-SADAR")
            .build();
        given(officerRepository.findById("officer-sharma")).willReturn(Optional.of(inactiveOfficer));

        // When / Then
        assertThatThrownBy(() ->
            assignmentService.assignOfficer("patrol-001", validRequest, "sho-001")
        ).isInstanceOf(IllegalArgumentException.class)
         .hasMessageContaining("not active");

        then(rLock).should().unlock();  // still must release the lock
    }
}