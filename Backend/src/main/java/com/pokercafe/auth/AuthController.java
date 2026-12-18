package com.pokercafe.auth;

import com.pokercafe.security.*;
import com.pokercafe.user.Accounts;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    public record Login(@NotBlank @Size(max=80) String username,@NotBlank @Size(max=256) String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record Change(@NotBlank @Size(max=256) String currentPassword,@NotBlank @Size(max=72) String newPassword) {
        @Override public String toString() { return "Change[redacted]"; }
    }
    public record Csrf(String headerName,String token) {
        @Override public String toString() { return "Csrf[redacted]"; }
    }
    private final SessionService sessions;
    private final CookiePolicy cookies;
    private final Accounts accounts;
    private final CookieCsrfTokenRepository csrfRepository;
    public AuthController(SessionService sessions,CookiePolicy cookies,Accounts accounts,CookieCsrfTokenRepository csrfRepository) {
        this.sessions=sessions; this.cookies=cookies; this.accounts=accounts; this.csrfRepository=csrfRepository;
    }

    @GetMapping("/csrf") @Operation(summary="Obtain CSRF token for cookie-based POST requests")
    public Csrf csrf(CsrfToken token) { return new Csrf(token.getHeaderName(),token.getToken()); }

    @PostMapping("/login") @Operation(summary="Authenticate with password and CSRF header")
    public AccessTokens.Access login(@Valid @RequestBody Login input,HttpServletRequest req,HttpServletResponse res) {
        var issued=sessions.login(input.username,input.password,req.getRemoteAddr());
        csrfRepository.saveToken(null,req,res);
        return deliver(issued,res);
    }

    @PostMapping("/refresh") @Operation(summary="Rotate the refresh cookie, requires CSRF")
    public AccessTokens.Access refresh(HttpServletRequest req,HttpServletResponse res) {
        return deliver(sessions.refresh(raw(req)),res);
    }

    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT) @Operation(summary="Revoke this device, requires CSRF")
    public void logout(HttpServletRequest req,HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE,cookies.cookie("",Duration.ZERO).toString());
        sessions.logout(raw(req));
        csrfRepository.saveToken(null,req,res);
    }

    @PostMapping("/logout-all") @ResponseStatus(HttpStatus.NO_CONTENT) @SecurityRequirement(name="bearer")
    @Operation(summary="Revoke every session of the authenticated user")
    public void logoutAll(@AuthenticationPrincipal Jwt jwt,HttpServletResponse res) {
        sessions.logoutAll(UUID.fromString(jwt.getSubject()));
        res.addHeader(HttpHeaders.SET_COOKIE,cookies.cookie("",Duration.ZERO).toString());
    }

    @GetMapping("/me") @SecurityRequirement(name="bearer") @Operation(summary="Read own profile and effective permissions")
    public Accounts.Profile me(@AuthenticationPrincipal Jwt jwt) { return accounts.profile(UUID.fromString(jwt.getSubject())); }

    @PostMapping("/change-password") @ResponseStatus(HttpStatus.NO_CONTENT) @SecurityRequirement(name="bearer")
    @Operation(summary="Verify current password and revoke all sessions")
    public void change(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Change input,HttpServletResponse res) {
        sessions.changePassword(UUID.fromString(jwt.getSubject()),input.currentPassword,input.newPassword);
        res.addHeader(HttpHeaders.SET_COOKIE,cookies.cookie("",Duration.ZERO).toString());
    }
    private String raw(HttpServletRequest req) {
        if (req.getCookies()!=null) for (var cookie:req.getCookies()) if (cookie.getName().equals(cookies.name())) return cookie.getValue();
        return null;
    }
    private AccessTokens.Access deliver(SessionService.Issued result,HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE,cookies.cookie(result.refresh(),Duration.between(Instant.now(),result.expires())).toString());
        return result.access();
    }
}
