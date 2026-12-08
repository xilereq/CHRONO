package pl.chrono.workforceapi.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.chrono.usermanager.api.I_ManagerDelegationService;
import pl.chrono.usermanager.dto.request.CreateManagerDelegationRequest;
import pl.chrono.usermanager.dto.response.ManagerDelegationDto;
import pl.chrono.usermanager.service.AuthService;

@RestController
@RequestMapping("/api/delegations")
@Tag(name = "Delegations", description =
    "Temporary hand-over of a manager's permissions to a deputy. While a delegation is "
    + "ACTIVE the deputy can review the manager's team applications, work log requests, "
    + "dashboard and reports. Status: SCHEDULED, ACTIVE, EXPIRED or REVOKED.")
public class ManagerDelegationController extends BaseController {

  private final I_ManagerDelegationService delegationService;

  public ManagerDelegationController(AuthService authService,
                                     I_ManagerDelegationService delegationService) {
    super(authService);
    this.delegationService = delegationService;
  }

  @PostMapping
  @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN', 'HR')")
  @Operation(
      summary = "Create a delegation",
      description = "A manager delegates their own permissions (omit managerId). "
          + "ADMIN and HR may pass managerId to delegate on behalf of any manager. "
          + "Both dates are inclusive; the start date must not be in the past. "
          + "The deputy must be active and employed for the whole period and must not "
          + "be absent themselves (have their own delegation overlapping the period).")
  @ApiResponse(responseCode = "201", description = "Delegation created")
  @ApiResponse(responseCode = "400", description = "DELEGATION_INVALID_PERIOD, "
      + "DELEGATION_INVALID_DEPUTY, DELEGATION_NOT_A_MANAGER or request validation error")
  @ApiResponse(responseCode = "403",
      description = "DELEGATION_FORBIDDEN - a manager tried to delegate for someone else")
  @ApiResponse(responseCode = "404",
      description = "USER_NOT_FOUND - manager or deputy does not exist")
  @ApiResponse(responseCode = "409", description = "DELEGATION_OVERLAPPING - "
      + "the manager already has a non-revoked delegation in this period")
  public ResponseEntity<ManagerDelegationDto> createDelegation(
      @RequestHeader("Authorization") String token,
      @Valid @RequestBody CreateManagerDelegationRequest request) {

    Integer requesterId = extractId(token);
    ManagerDelegationDto created = delegationService.createDelegation(request, requesterId);
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @PatchMapping("/{delegationId}/revoke")
  @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN', 'HR')")
  @Operation(
      summary = "Revoke a delegation",
      description = "Ends a scheduled or active delegation immediately. Allowed for the delegating "
          + "manager, ADMIN and HR. The deputy cannot revoke their own delegation.")
  @ApiResponse(responseCode = "200", description = "Delegation revoked")
  @ApiResponse(responseCode = "403", description = "DELEGATION_FORBIDDEN")
  @ApiResponse(responseCode = "404", description = "DELEGATION_NOT_FOUND")
  @ApiResponse(responseCode = "409",
      description = "DELEGATION_ALREADY_FINISHED - already revoked or expired")
  public ResponseEntity<ManagerDelegationDto> revokeDelegation(
      @RequestHeader("Authorization") String token,
      @Parameter(description = "Delegation ID") @PathVariable Long delegationId) {

    Integer requesterId = extractId(token);
    return ResponseEntity.ok(delegationService.revokeDelegation(delegationId, requesterId));
  }

  @GetMapping("/given")
  @PreAuthorize("hasRole('MANAGER')")
  @Operation(summary = "Delegations given by me",
      description = "All delegations of the logged-in manager, "
          + "including revoked and expired, newest first.")
  @ApiResponse(responseCode = "200", description = "List of delegations")
  public ResponseEntity<List<ManagerDelegationDto>> getGivenDelegations(
      @RequestHeader("Authorization") String token) {

    return ResponseEntity.ok(delegationService.getDelegationsGivenBy(extractId(token)));
  }

  @GetMapping("/received")
  @PreAuthorize("hasAnyRole('EMPLOYEE', 'MANAGER', 'HR', 'ADMIN')")
  @Operation(summary = "Delegations received by me",
      description = "All delegations where the logged-in user is the deputy, newest first.")
  @ApiResponse(responseCode = "200", description = "List of delegations")
  public ResponseEntity<List<ManagerDelegationDto>> getReceivedDelegations(
      @RequestHeader("Authorization") String token) {

    return ResponseEntity.ok(delegationService.getDelegationsReceivedBy(extractId(token)));
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'HR')")
  @Operation(summary = "All delegations",
      description = "Every delegation in the system, newest first.")
  @ApiResponse(responseCode = "200", description = "List of delegations")
  public ResponseEntity<List<ManagerDelegationDto>> getAllDelegations() {
    return ResponseEntity.ok(delegationService.getAllDelegations());
  }
}
