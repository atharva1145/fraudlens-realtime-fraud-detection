package com.fraudlens.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final JwtService jwtService;
    private final Map<String, DemoCredential> directory;

    public AuthController(JwtService jwtService, PasswordEncoder passwordEncoder) {
        this.jwtService = jwtService;
        this.directory = Map.of(
                "admin@fraudlens.io", new DemoCredential(
                        "admin@fraudlens.io",
                        passwordEncoder.encode("Admin@123"),
                        "ADMIN",
                        "Alex Mercer (Platform Admin)"),
                "sophia.vance@fraudlens.io", new DemoCredential(
                        "sophia.vance@fraudlens.io",
                        passwordEncoder.encode("Analyst@123"),
                        "ANALYST",
                        "Sophia Vance (Lead Fraud Analyst)"),
                "viewer@fraudlens.io", new DemoCredential(
                        "viewer@fraudlens.io",
                        passwordEncoder.encode("Viewer@123"),
                        "VIEWER",
                        "Audit Observer (Read-Only)")
        );
        this.passwordEncoder = passwordEncoder;
    }

    private final PasswordEncoder passwordEncoder;

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest req) {
        DemoCredential user = directory.get(req.email().trim().toLowerCase());
        if (user == null || !passwordEncoder.matches(req.password(), user.passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid FraudLens credentials");
        }
        String token = jwtService.generateToken(user.email(), user.role(), user.displayName());
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("accessToken", token);
        resp.put("tokenType", "Bearer");
        resp.put("email", user.email());
        resp.put("role", user.role());
        resp.put("displayName", user.displayName());
        return resp;
    }

    @GetMapping("/me")
    public Map<String, Object> me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(String.valueOf(authentication.getPrincipal()))) {
            return Map.of("authenticated", false, "role", "ANONYMOUS");
        }
        DemoCredential cred = directory.get(authentication.getName());
        String role = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority().replace("ROLE_", ""))
                .findFirst().orElse("VIEWER");
        return Map.of(
                "authenticated", true,
                "email", authentication.getName(),
                "role", role,
                "displayName", cred != null ? cred.displayName() : authentication.getName());
    }

    @GetMapping("/demo-accounts")
    public List<Map<String, String>> demoAccounts() {
        return List.of(
                Map.of("email", "admin@fraudlens.io", "password", "Admin@123", "role", "ADMIN", "scope", "Full rule studio, case resolution & freeze controls"),
                Map.of("email", "sophia.vance@fraudlens.io", "password", "Analyst@123", "role", "ANALYST", "scope", "Case triage, alert ack & account freezes (read-only rules)"),
                Map.of("email", "viewer@fraudlens.io", "password", "Viewer@123", "role", "VIEWER", "scope", "Read-only monitoring & dataset inspection")
        );
    }

    public record LoginRequest(
            @NotBlank String email,
            @NotBlank String password
    ) {
    }

    private record DemoCredential(String email, String passwordHash, String role, String displayName) {
    }
}
