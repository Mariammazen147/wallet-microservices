package com.mariam.wallet.user.auth;

import com.mariam.wallet.user.api.dto.AuthResponse;
import com.mariam.wallet.user.api.dto.LoginRequest;
import com.mariam.wallet.user.api.dto.RegisterRequest;
import com.mariam.wallet.user.api.dto.UserResponse;
import com.mariam.wallet.user.domain.KycStatus;
import com.mariam.wallet.user.domain.User;
import com.mariam.wallet.user.domain.UserRepository;
import com.mariam.wallet.user.error.EmailAlreadyUsedException;
import com.mariam.wallet.user.error.InvalidCredentialsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository users;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4); // low cost keeps tests fast
    private AuthService authService;

    @BeforeEach
    void setUp() {
        JwtService jwtService = new JwtService(
                new JwtProperties("test-secret-test-secret-test-secret-123456", Duration.ofMinutes(15)),
                Clock.systemUTC());
        authService = new AuthService(users, passwordEncoder, jwtService);
    }

    @Test
    void registerStoresBcryptHashAndNormalisedEmail() {
        when(users.existsByEmailIgnoreCase("mariam@example.com")).thenReturn(false);
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = authService.register(new RegisterRequest(" Mariam@Example.com ", "Mariam", "s3cretPass"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("mariam@example.com");
        assertThat(saved.getValue().getPasswordHash()).isNotEqualTo("s3cretPass").startsWith("$2a$");
        assertThat(passwordEncoder.matches("s3cretPass", saved.getValue().getPasswordHash())).isTrue();
        assertThat(response.kycStatus()).isEqualTo(KycStatus.UNVERIFIED);
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(users.existsByEmailIgnoreCase("taken@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("taken@example.com", "X", "password123")))
                .isInstanceOf(EmailAlreadyUsedException.class);
        verify(users, never()).save(any());
    }

    @Test
    void loginReturnsTokenForCorrectPassword() {
        User user = new User("mariam@example.com", "Mariam", passwordEncoder.encode("s3cretPass"));
        when(users.findByEmailIgnoreCase("mariam@example.com")).thenReturn(Optional.of(user));

        AuthResponse response = authService.login(new LoginRequest("mariam@example.com", "s3cretPass"));

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(900);
    }

    @Test
    void loginFailsWithWrongPassword() {
        User user = new User("mariam@example.com", "Mariam", passwordEncoder.encode("s3cretPass"));
        when(users.findByEmailIgnoreCase("mariam@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("mariam@example.com", "wrong-password")))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void loginFailsWithUnknownEmailUsingSameError() {
        when(users.findByEmailIgnoreCase("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("ghost@example.com", "whatever1")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
    }
}
