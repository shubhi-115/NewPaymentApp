package com.paymenttracker.user;

import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminUserService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public AdminUserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return users.findAll(Sort.by(Sort.Direction.ASC, "pfNumber")).stream()
                .map(AdminUserService::toResponse)
                .toList();
    }

    @Transactional
    public void resetPassword(Long userId, String password) {
        AppUser user = findUser(userId);
        user.updatePasswordHash(passwordEncoder.encode(password));
        users.saveAndFlush(user);
    }

    @Transactional
    public void setActive(String administratorPfNumber, Long userId, boolean active) {
        AppUser user = findUser(userId);
        if (!active && !user.isActive()) return;

        if (!active && "ADMIN".equals(user.getRole())) {
            if (user.getPfNumber().equals(administratorPfNumber)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "You cannot deactivate the administrator account you are using.");
            }
            if (users.countByRoleAndActiveTrue("ADMIN") <= 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "The last active administrator cannot be deactivated.");
            }
        }

        user.setActive(active);
        users.saveAndFlush(user);
    }

    private AppUser findUser(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));
    }

    private static UserResponse toResponse(AppUser user) {
        return new UserResponse(user.getId(), user.getPfNumber(), user.getRole(),
                user.getTeam() == null ? null : user.getTeam().name(), user.isActive(),
                user.getCreatedAt(), user.getUpdatedAt());
    }

    public record UserResponse(Long id, String pfNumber, String role, String team, boolean active,
                               java.time.Instant createdAt, java.time.Instant updatedAt) {}
}
