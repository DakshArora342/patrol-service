package in.copmap.patrol.domain.model;

import in.copmap.patrol.domain.enums.OfficerRank;
import lombok.Data;
import lombok.Builder;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@Document(collection = "officers")
public class Officer {

    @Id
    private String id;

    /**
     * Government-issued unique badge number (e.g., "HR/IND/2341").
     * Used as the business identifier; the _id is only for DB ops.
     */
    @Indexed(unique = true)
    private String badgeNumber;

    private String name;
    private OfficerRank rank;

    /**
     * Police station code this officer belongs to (e.g., "FAR-SADAR").
     * All operations are scoped to this code — an officer cannot be
     * assigned to a patrol outside their station's jurisdiction
     * without explicit inter-station transfer logged separately.
     */
    @Indexed
    private String stationCode;

    /**
     * The beat/zone this officer is regularly assigned to.
     * Used by the assignment service to find best-fit officers
     * for a patrol in a given area without explicit specification.
     */
    private String defaultBeatId;

    /** Phone number for OTP-based auth and WhatsApp alerts. */
    private String phone;

    /**
     * Soft-delete / leave flag. We never hard-delete officers from
     * the system — audit trails must remain intact. Instead, we
     * mark them inactive. Inactive officers cannot be assigned.
     */
    @Builder.Default
    private boolean active = true;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;
}