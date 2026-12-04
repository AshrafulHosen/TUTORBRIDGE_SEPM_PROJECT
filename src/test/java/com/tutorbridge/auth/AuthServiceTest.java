package com.tutorbridge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tutorbridge.auth.dto.AuthDtos.AuthResponse;
import com.tutorbridge.auth.dto.AuthDtos.LoginRequest;
import com.tutorbridge.auth.dto.AuthDtos.RegisterRequest;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.TooManyRequestsException;
import com.tutorbridge.monitoring.BusinessMetrics;
import com.tutorbridge.user.GuardianProfile;
import com.tutorbridge.user.GuardianProfileRepository;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import com.tutorbridge.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TutorProfileRepository tutorProfileRepository;

    @Mock
    private GuardianProfileRepository guardianProfileRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private LoginRateLimiter loginRateLimiter;

    @Mock
    private TokenDenylist tokenDenylist;

    @Mock
    private BusinessMetrics businessMetrics;

    private Clock clock;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);
        authService = new AuthService(
                userRepository,
                tutorProfileRepository,
                guardianProfileRepository,
                passwordEncoder,
                jwtService,
                loginRateLimiter,
                tokenDenylist,
                clock,
                businessMetrics);
    }

    @Test
    void guardianRegistrationCreatesGuardianProfileAndNormalizesPhone() {
        RegisterRequest request = new RegisterRequest(
                "Farhana Akter",
                "Farhana@Example.com",
                "Secret123",
                "+880 1711-000111",
                Role.GUARDIAN);
        when(userRepository.existsByEmailIgnoreCase("farhana@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123")).thenReturn("$2a$12$encodedHash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.issue(any(User.class))).thenReturn("jwt-token");
        when(jwtService.ttlSeconds()).thenReturn(3600L);

        AuthResponse response = authService.register(request);

        assertThat(response.token()).isEqualTo("jwt-token");
        assertThat(response.user().email()).isEqualTo("farhana@example.com");
        assertThat(response.user().phone()).isEqualTo("01711000111");
        assertThat(response.user().role()).isEqualTo(Role.GUARDIAN);
        verify(guardianProfileRepository).save(any(GuardianProfile.class));
        verify(tutorProfileRepository, never()).save(any());
    }

    @Test
    void tutorRegistrationCreatesTutorProfile() {
        RegisterRequest request = new RegisterRequest(
                "Tariq Hasan",
                "tariq@example.com",
                "Secret123",
                "01711000222",
                Role.TUTOR);
        when(userRepository.existsByEmailIgnoreCase("tariq@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123")).thenReturn("$2a$12$encodedHash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.issue(any(User.class))).thenReturn("jwt-token");
        when(jwtService.ttlSeconds()).thenReturn(3600L);

        AuthResponse response = authService.register(request);

        assertThat(response.user().role()).isEqualTo(Role.TUTOR);
        verify(tutorProfileRepository).save(any(TutorProfile.class));
        verify(guardianProfileRepository, never()).save(any());
    }

    @Test
    void adminSelfRegistrationIsRejectedWithoutSaving() {
        RegisterRequest request = new RegisterRequest(
                "Admin Wannabe",
                "admin2@example.com",
                "Secret123",
                "01711000333",
                Role.ADMIN);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(BadRequestException.class);

        verify(userRepository, never()).save(any());
        verify(tutorProfileRepository, never()).save(any());
        verify(guardianProfileRepository, never()).save(any());
    }

    @Test
    void duplicateEmailIsRejectedWithoutSaving() {
        RegisterRequest request = new RegisterRequest(
                "Duplicate User",
                "existing@example.com",
                "Secret123",
                "01711000444",
                Role.GUARDIAN);
        when(userRepository.existsByEmailIgnoreCase("existing@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void passwordIsStoredOnlyAsEncoderHash() {
        RegisterRequest request = new RegisterRequest(
                "Nabil Rahman",
                "nabil@example.com",
                "PlainPass1",
                "01711000555",
                Role.TUTOR);
        when(userRepository.existsByEmailIgnoreCase("nabil@example.com")).thenReturn(false);
        when(passwordEncoder.encode("PlainPass1")).thenReturn("$2a$12$hashedPasswordValue");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.issue(any(User.class))).thenReturn("jwt-token");

        authService.register(request);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("$2a$12$hashedPasswordValue");
        assertThat(captor.getValue().getPasswordHash()).doesNotContain("PlainPass1");
    }

    @Test
    void wrongPasswordAndUnknownEmailThrowBadCredentialsWithSharedMessage() {
        User existing = new User("Sadia", "sadia@example.com", "$2a$12$hash", "01711000666", Role.GUARDIAN);
        when(userRepository.findByEmailIgnoreCase("sadia@example.com")).thenReturn(Optional.of(existing));
        when(userRepository.findByEmailIgnoreCase("unknown@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.matches("Wrong123", "$2a$12$hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("sadia@example.com", "Wrong123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(AuthService.INVALID_CREDENTIALS_MESSAGE);

        assertThatThrownBy(() -> authService.login(new LoginRequest("unknown@example.com", "Wrong123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(AuthService.INVALID_CREDENTIALS_MESSAGE);

        verify(loginRateLimiter).recordFailure("sadia@example.com");
        verify(loginRateLimiter).recordFailure("unknown@example.com");
        verify(businessMetrics, times(2)).loginFailed();
    }

    @Test
    void suspendedUserLoginThrowsDisabledException() {
        User suspended = new User("Spam Tutor", "spam@example.com", "$2a$12$hash", "01711000777", Role.TUTOR);
        suspended.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findByEmailIgnoreCase("spam@example.com")).thenReturn(Optional.of(suspended));
        when(passwordEncoder.matches("Valid123", "$2a$12$hash")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("spam@example.com", "Valid123")))
                .isInstanceOf(DisabledException.class);
        verify(businessMetrics).loginFailed();
    }

    @Test
    void successfulLoginCountsOnlyAfterTokenIsIssued() {
        User user = new User("Sadia", "sadia@example.com", "hash", "01711000666", Role.GUARDIAN);
        when(userRepository.findByEmailIgnoreCase("sadia@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Secret123", "hash")).thenReturn(true);
        when(jwtService.issue(user)).thenReturn("issued-token");

        AuthResponse response = authService.login(new LoginRequest("sadia@example.com", "Secret123"));

        assertThat(response.token()).isEqualTo("issued-token");
        verify(businessMetrics).loginSucceeded();
        verify(businessMetrics, never()).loginFailed();
    }

    @Test
    void rateLimitedLoginCountsAsFailedAttempt() {
        doThrow(new TooManyRequestsException("Wait", 60))
                .when(loginRateLimiter).checkAllowed("sadia@example.com");

        assertThatThrownBy(() -> authService.login(new LoginRequest("sadia@example.com", "Secret123")))
                .isInstanceOf(TooManyRequestsException.class);
        verify(businessMetrics).loginFailed();
        verify(userRepository, never()).findByEmailIgnoreCase(anyString());
    }

    @Test
    void logoutStoresJtiInDenylist() {
        Instant expiresAt = Instant.parse("2026-11-30T13:00:00Z");
        Jwt jwt = Jwt.withTokenValue("token-value")
                .header("alg", "HS256")
                .subject("42")
                .jti("jti-12345")
                .expiresAt(expiresAt)
                .build();

        authService.logout(jwt);

        verify(tokenDenylist).revoke("jti-12345", expiresAt);
    }
}
