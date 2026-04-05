package in.copmap.patrol.domain.model;

import in.copmap.patrol.domain.enums.PatrolStatus;
import in.copmap.patrol.domain.enums.PatrolType;
import lombok.Builder;
import lombok.Data;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.geo.GeoJsonPolygon;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexType;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexed;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@Document(collection = "patrols")
public class Patrol {

    @Id
    private String id;

    @Indexed
    private String stationCode;

    private PatrolType type;

    @Builder.Default
    private PatrolStatus status = PatrolStatus.PLANNED;

    /** The officer (SI or above) who created this patrol plan. */
    private String plannedByOfficerId;

    /**
     * Ordered list of waypoints the patrol must pass through.
     * For NAKABANDI, this is a single checkpoint location.
     * For BANDOBAST, each sector has its own waypoint set.
     */
    @Builder.Default
    private List<Waypoint> route = new ArrayList<>();

    /**
     * The geofence boundary for this operation.
     * Indexed as 2dsphere for native MongoDB geo queries.
     *
     * TRADE-OFF: We store the geofence here rather than computing it
     * dynamically from waypoints, because:
     * 1. Real patrol areas are often irregular polygons (not convex hulls)
     * 2. The SHO may draw the boundary on a map differently from the route
     */
    @GeoSpatialIndexed(type = GeoSpatialIndexType.GEO_2DSPHERE)
    private GeoJsonPolygon boundary;

    private Instant scheduledStart;
    private Instant scheduledEnd;
    private Instant actualStart;
    private Instant actualEnd;

    /** Free-text briefing notes added by the SHO before deployment. */
    private String briefingNotes;

    /**
     * Immutable audit trail — append only.
     * Records who changed what and when throughout the patrol lifecycle.
     * We deliberately do NOT update these entries; they are only appended.
     */
    @Builder.Default
    private List<AuditEntry> auditTrail = new ArrayList<>();

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    // ── Nested types ──────────────────────────────────────────────────────────

    /**
     * A geographic checkpoint on the patrol route.
     * For FOOT_PATROL: markets, intersections, residential zones.
     * For VEHICLE_PATROL: highway segments, toll plazas.
     * For NAKABANDI: the checkpoint itself (usually one).
     */
    @Data
    @Builder
    public static class Waypoint {
        private String waypointId;
        private String label;          // e.g., "Main Chowk", "Entry Gate A"
        private double latitude;
        private double longitude;
        private int sequenceOrder;     // 1-based, defines route order
        /**
         * Radius in meters within which an officer's location ping
         * counts as "reached this waypoint". Set to 50m for foot
         * patrol (narrow streets), 200m for vehicle (highway margins).
         */
        private int reachRadiusMeters;
    }

    /**
     * One entry in the audit trail for this patrol.
     * actorId is the officerId who performed the action.
     */
    @Data
    @Builder
    public static class AuditEntry {
        private String actorId;
        private String action;      // e.g., "PATROL_STARTED", "OFFICER_ASSIGNED"
        private String detail;      // human-readable context
        private Instant timestamp;
    }
}