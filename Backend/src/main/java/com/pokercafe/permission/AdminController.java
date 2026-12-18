package com.pokercafe.permission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.*;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('ADMIN')")
@SecurityScheme(name="bearer",type=SecuritySchemeType.HTTP,scheme="bearer",bearerFormat="JWT")
@SecurityRequirement(name="bearer")
public class AdminController {
    public record Codes(List<String> codes) {}
    public record Grants(@NotNull @Size(max=128) Set<@NotBlank @Size(max=48) String> permissions) {}
    public record Assign(@NotBlank @Size(max=32) String role) {}
    public record Status(@NotNull Boolean active) {}
    public record Reset(@NotBlank @Size(max=72) String newPassword) {
        @Override public String toString() { return "Reset[redacted]"; }
    }
    private final Administration admin;
    public AdminController(Administration admin) { this.admin=admin; }
    private static final String MANAGE="hasRole('ADMIN') and hasAuthority('ACCOUNT_MANAGE')";

    @GetMapping("/roles") @Operation(summary="Admin: list role codes")
    public Codes roles() { return new Codes(admin.roles()); }
    @GetMapping("/permissions") @Operation(summary="Admin: list permission codes")
    public Codes permissions() { return new Codes(admin.permissions()); }
    @GetMapping("/roles/{roleId}/permissions") @Operation(summary="Admin: read a role's grants")
    public Codes grants(@PathVariable String roleId) { return new Codes(admin.grants(roleId)); }
    @PutMapping("/roles/{roleId}/permissions") @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary="Admin: replace the complete set of grants for a non-admin role")
    public void replace(@AuthenticationPrincipal Jwt jwt,@PathVariable String roleId,@Valid @RequestBody Grants data) {
        admin.replace(UUID.fromString(jwt.getSubject()),roleId,data.permissions);
    }
    @PutMapping("/users/{id}/role") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(MANAGE)
    @Operation(summary="Admin with ACCOUNT_MANAGE: assign role and revoke sessions")
    public void role(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody Assign data) {
        admin.role(UUID.fromString(jwt.getSubject()),id,data.role);
    }
    @PutMapping("/users/{id}/status") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(MANAGE)
    @Operation(summary="Admin with ACCOUNT_MANAGE: lock or unlock account")
    public void status(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody Status data) {
        admin.status(UUID.fromString(jwt.getSubject()),id,data.active);
    }
    @PostMapping("/users/{id}/password-reset") @ResponseStatus(HttpStatus.NO_CONTENT) @PreAuthorize(MANAGE)
    @Operation(summary="Admin with ACCOUNT_MANAGE: replace password and revoke sessions")
    public void reset(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody Reset data) {
        admin.reset(UUID.fromString(jwt.getSubject()),id,data.newPassword);
    }
}
