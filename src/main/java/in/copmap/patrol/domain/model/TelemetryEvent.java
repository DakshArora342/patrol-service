package in.copmap.patrol.domain.model;

import lombok.Builder;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@Document(collection = "telemetry_events")
@CompoundIndexes({
    @CompoundIndex(name = "officer_time_idx", def = "{'officerId': 1, 'deviceTimestamp': -1}"),
    @CompoundIndex(name = "patrol_time_idx", def = "{'patrolId': 1, 'deviceTimestamp': -1}")
})
public class TelemetryEvent {

    @Id
    private String id;

    @Indexed
    private String officerId;

    private String patrolId;
    private String assignmentId;

    private double latitude;
    private double longitude;

    /** Battery % at time of ping — used to predict if device will go offline */
    private int batteryPercent;

    /** Network type the device was on when this event was captured */
    private NetworkType networkType;

    /**
     * Accuracy of GPS fix in meters. High values (>50m) are common in
     * dense urban areas. We should not fire precision alerts if accuracy is poor.
     */
    private double accuracyMeters;

    /**
     * When this event occurred on the officer's device.
     * This is the authoritative timestamp for ordering.
     * It can be in the past for offline-synced events.
     */
    private Instant deviceTimestamp;

    /** When this event was received by our server. */
    private Instant serverReceivedAt;

    /**
     * True if this event was sent as part of an offline sync batch.
     * We use this flag to skip real-time alert processing for stale events.
     */
    @Builder.Default
    private boolean offlineSynced = false;

    /** Waypoint reached in this ping, if applicable. */
    private String reachedWaypointId;

    public enum NetworkType {
        CELLULAR_4G, CELLULAR_3G, CELLULAR_2G, WIFI, OFFLINE
    }
}