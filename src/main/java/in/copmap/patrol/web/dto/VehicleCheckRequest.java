package in.copmap.patrol.web.dto;

import jakarta.validation.constraints.NotBlank;

public record VehicleCheckRequest(
    @NotBlank(message = "Vehicle number is required")
    String vehicleNumber,
    String vehicleType,
    boolean isSuspicious,
    String notes
) {}