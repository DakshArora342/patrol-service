package in.copmap.patrol.web.dto;

import jakarta.validation.constraints.NotBlank;

public record AssignOfficerRequest(
    @NotBlank String officerId,
    @NotBlank String role,
    String sectorId
) {}
