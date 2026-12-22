package com.paymenttracker.auth;

import com.paymenttracker.security.JwtService;
import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.Team;
import com.paymenttracker.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/signup")
    public AuthResponse signup(@Valid @RequestBody SignupRequest request) {
        String pfNumber = request.pfNumber().trim();
        if (users.existsByPfNumber(pfNumber)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That PF number is already registered.");
        }
        Team team;
        try {
            team = Team.valueOf(request.team().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid team.");
        }
        AppUser user = users.save(new AppUser(
                pfNumber, passwordEncoder.encode(request.password()), team, "USER"));
        return response(user);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        AppUser user = users.findByPfNumber(request.pfNumber().trim())
                .filter(account -> account.isActive()
                        && passwordEncoder.matches(request.password(), account.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "PF number or password is incorrect."));
        return response(user);
    }

    private AuthResponse response(AppUser user) {
        return new AuthResponse(jwtService.createToken(user.getPfNumber()), user.getPfNumber(),
                user.getRole(), user.getTeam() == null ? null : user.getTeam().name());
    }

    public record SignupRequest(
            @NotBlank @Pattern(regexp = "[0-9]{7}", message = "PF number must contain exactly seven digits") String pfNumber,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank String team) {}

    public record LoginRequest(
            @NotBlank @Pattern(regexp = "[0-9]{7}", message = "PF number must contain exactly seven digits") String pfNumber,
            @NotBlank String password) {}

    public record AuthResponse(String token, String pfNumber, String role, String team) {}
}
