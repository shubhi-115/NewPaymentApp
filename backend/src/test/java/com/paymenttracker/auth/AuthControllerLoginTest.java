package com.paymenttracker.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paymenttracker.security.JwtService;
import com.paymenttracker.user.AppUser;
import com.paymenttracker.user.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class AuthControllerLoginTest {
    @Test
    void inactiveAccountCannotSignInEvenWithTheCorrectPassword() {
        var users = mock(UserRepository.class);
        var passwordEncoder = mock(PasswordEncoder.class);
        var user = new AppUser("7654321", "hash", com.paymenttracker.user.Team.MBS, "USER");
        user.setActive(false);
        when(users.findByPfNumber("7654321")).thenReturn(Optional.of(user));
        var controller = new AuthController(users, passwordEncoder, mock(JwtService.class));

        assertThatThrownBy(() -> controller.login(new AuthController.LoginRequest("7654321", "password123")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("PF number or password is incorrect");
        verify(passwordEncoder, never()).matches("password123", "hash");
    }
}
