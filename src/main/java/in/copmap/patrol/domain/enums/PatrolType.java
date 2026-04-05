package in.copmap.patrol.domain.enums;

public enum PatrolType {
    FOOT_PATROL,       // Officers walking a beat — dense areas like markets
    VEHICLE_PATROL,    // PCR van or motorcycle patrol — highways, outskirts
    NAKABANDI,         // Fixed vehicle checkpoint — logged per vehicle checked
    BANDOBAST          // Event/VIP security — multiple teams, sector-wise
}