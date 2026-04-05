package in.copmap.patrol.domain.enums;

public enum PatrolStatus {
    PLANNED,   // Created by SHO, not yet started
    ACTIVE,    // Officers deployed and tracking
    PAUSED,    // Temporarily halted (shift break, weather)
    CLOSED,    // Operation ended normally
    ABORTED    // Cancelled before completion — reason must be logged
}