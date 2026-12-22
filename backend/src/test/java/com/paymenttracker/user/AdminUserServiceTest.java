package com.paymenttracker.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class AdminUserServiceTest {
    @Test
    void initializesUserTimestampsTogetherAndRefreshesModifiedTime() {
        var user = new AppUser("7654321", "hash", Team.MBS, "USER");

        user.setCreationTimestamps();
        Instant createdAt = user.getCreatedAt();
        assertThat(user.getUpdatedAt()).isEqualTo(createdAt);
        user.setActive(false);
        user.setUpdatedTimestamp();

        assertThat(createdAt).isNotNull();
        assertThat(user.getUpdatedAt()).isAfterOrEqualTo(createdAt);
    }

    @Test
    void resetPasswordStoresOnlyTheEncodedPassword() {
        var users = mock(UserRepository.class);
        var encoder = mock(PasswordEncoder.class);
        var user = new AppUser("7654321", "old-hash", Team.MBS, "USER");
        when(users.findById(5L)).thenReturn(Optional.of(user));
        when(encoder.encode("NewStrongPassword")).thenReturn("new-hash");
        var service = new AdminUserService(users, encoder);

        service.resetPassword(5L, "NewStrongPassword");

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        verify(users).saveAndFlush(user);
    }

    @Test
    void deactivatesAccountWithoutDeletingIt() {
        var users = mock(UserRepository.class);
        var user = new AppUser("7654321", "hash", Team.MBS, "USER");
        when(users.findById(5L)).thenReturn(Optional.of(user));
        var service = new AdminUserService(users, mock(PasswordEncoder.class));

        service.setActive("1234567", 5L, false);

        assertThat(user.isActive()).isFalse();
        verify(users).saveAndFlush(user);
        verify(users, never()).delete(user);
    }

    @Test
    void preventsDeactivatingTheSignedInAdministrator() {
        var users = mock(UserRepository.class);
        var admin = new AppUser("1234567", "hash", null, "ADMIN");
        when(users.findById(5L)).thenReturn(Optional.of(admin));
        var service = new AdminUserService(users, mock(PasswordEncoder.class));

        assertThatThrownBy(() -> service.setActive("1234567", 5L, false))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("cannot deactivate");
        verify(users, never()).saveAndFlush(admin);
    }

    @Test
    void preventsDeactivatingTheLastActiveAdministrator() {
        var users = mock(UserRepository.class);
        var admin = new AppUser("7654321", "hash", null, "ADMIN");
        when(users.findById(5L)).thenReturn(Optional.of(admin));
        when(users.countByRoleAndActiveTrue("ADMIN")).thenReturn(1L);
        var service = new AdminUserService(users, mock(PasswordEncoder.class));

        assertThatThrownBy(() -> service.setActive("1234567", 5L, false))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("last active administrator");
        verify(users, never()).saveAndFlush(admin);
    }
}
