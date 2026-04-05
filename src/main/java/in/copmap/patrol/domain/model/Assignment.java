package in.copmap.patrol.domain.model;

import lombok.Builder;
import lombok.Data;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@Document(collection = "assignments")
@CompoundIndexes({
    // Prevents double-assigning an officer to overlapping patrols
    @CompoundIndex(name = "officer_patrol_idx", def = "{'officerId': 1, 'patrolId': 1}", unique = true),
    @CompoundIndex(name = "patrol_status_idx", def = "{'patrolId': 1, 'status': 1}")
})
public class Assignment {

    @Id
    private String id;

    @Indexed
    private String patrolId;

    @Indexed
    private String officerId;

    private String assignedByOfficerId;  // who did the assignment (SHO/SI)

    @Builder.Default
    private AssignmentStatus status = AssignmentStatus.ASSIGNED;

    private String role;   // e.g., "TEAM_LEADER", "FIELD_OFFICER", "DRIVER"

    /**
     * The sector this officer is covering within a bandobast.
     * Null for regular patrols. Used by the geofence checker to know
     * which polygon to check this officer against.
     */
    private String sectorId;

    private Instant assignedAt;
    private Instant reportedAt;    // when the officer confirmed deployment
    private Instant relievedAt;    // when the officer left the duty

    /** Reason stored when status changes to RELIEVED or REASSIGNED. */
    private String statusNote;

    @CreatedDate
    private Instant createdAt;

    public enum AssignmentStatus {
        ASSIGNED,    // SHO assigned, officer not yet confirmed
        ACTIVE,      // Officer has reported to duty
        RELIEVED,    // Ended normally
        REASSIGNED   // Replaced mid-duty
    }
}