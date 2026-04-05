package in.copmap.patrol.web.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import in.copmap.patrol.domain.model.Assignment;
import in.copmap.patrol.domain.model.Patrol;
import in.copmap.patrol.service.AssignmentService;
import in.copmap.patrol.service.PatrolService;
import in.copmap.patrol.web.dto.AssignOfficerRequest;
import in.copmap.patrol.web.dto.CreatePatrolRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/patrols")
@RequiredArgsConstructor
public class PatrolController {

    private final PatrolService patrolService;
    private final AssignmentService assignmentService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Patrol createPatrol(
            @Valid @RequestBody CreatePatrolRequest request,
            @RequestHeader("X-Officer-Id") String officerId,
            @RequestHeader(value = "X-Officer-Role", defaultValue = "OFFICER") String role) {

        if (!List.of("SI", "SHO", "INSPECTOR", "DSP", "SP").contains(role)) {
            throw new SecurityException("Only SI rank and above can create patrol plans");
        }

        return patrolService.createPatrol(request, officerId);
    }

    @GetMapping("/{id}")
    public Patrol getPatrol(@PathVariable String id) {
        return patrolService.findById(id);
    }

    @GetMapping
    public List<Patrol> listPatrolsByStation(
            @RequestParam String stationCode,
            @RequestParam(defaultValue = "ACTIVE") String status) {
        return patrolService.findByStationAndStatus(stationCode, status);
    }

    @PostMapping("/{id}/start")
    public Patrol startPatrol(
            @PathVariable String id,
            @RequestHeader("X-Officer-Id") String officerId) {
        return patrolService.startPatrol(id, officerId);
    }

    @PostMapping("/{id}/close")
    public Patrol closePatrol(
            @PathVariable String id,
            @RequestHeader("X-Officer-Id") String officerId,
            @RequestParam(required = false) String note) {
        return patrolService.closePatrol(id, officerId, note);
    }

    // ── Assignment sub-resource ───────────────────────────────────────────────

    @PostMapping("/{id}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public Assignment assignOfficer(
            @PathVariable String id,
            @Valid @RequestBody AssignOfficerRequest request,
            @RequestHeader("X-Officer-Id") String assignedBy) {
        return assignmentService.assignOfficer(id, request, assignedBy);
    }

    @PostMapping("/{patrolId}/assignments/{assignmentId}/confirm")
    public Assignment confirmDuty(
            @PathVariable String patrolId,
            @PathVariable String assignmentId,
            @RequestHeader("X-Officer-Id") String officerId) {
        return assignmentService.confirmReportingForDuty(assignmentId, officerId);
    }

    @PostMapping("/{id}/vehicle-checks")
    public Patrol logVehicleCheck(
            @PathVariable String id,
            @Valid @RequestBody in.copmap.patrol.web.dto.VehicleCheckRequest request,
            @RequestHeader("X-Officer-Id") String officerId) {
        return patrolService.logVehicleCheck(id, request, officerId);
    }

}