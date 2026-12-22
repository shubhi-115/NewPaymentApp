package com.paymenttracker.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {
    private final AdminUserService adminUsers;

    public AdminUserController(AdminUserService adminUsers) {
        this.adminUsers = adminUsers;
    }

    @GetMapping
    public List<AdminUserService.UserResponse> listUsers() {
        return adminUsers.listUsers();
    }

    @PutMapping("/{id}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable Long id,
                                              @Valid @RequestBody ResetPasswordRequest request) {
        adminUsers.resetPassword(id, request.password());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<Void> setStatus(Authentication authentication, @PathVariable Long id,
                                          @Valid @RequestBody UserStatusRequest request) {
        adminUsers.setActive(authentication.getName(), id, request.active());
        return ResponseEntity.noContent().build();
    }

    public record ResetPasswordRequest(@NotBlank @Size(min = 8, max = 72) String password) {}

    public record UserStatusRequest(@NotNull Boolean active) {}
}
