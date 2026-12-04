package com.tutorbridge.auth;

import com.tutorbridge.auth.dto.AuthDtos.AuthResponse;
import com.tutorbridge.auth.dto.AuthDtos.LoginRequest;
import com.tutorbridge.auth.dto.AuthDtos.RegisterRequest;
import com.tutorbridge.auth.dto.AuthDtos.UserSummary;
import com.tutorbridge.common.BadRequestException;
import com.tutorbridge.common.ConflictException;
import com.tutorbridge.common.NotFoundException;
import com.tutorbridge.common.TooManyRequestsException;
import com.tutorbridge.monitoring.BusinessMetrics;
import com.tutorbridge.user.GuardianProfile;
import com.tutorbridge.user.GuardianProfileRepository;
import com.tutorbridge.user.ProfileService;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.TutorProfileRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles registration, credential verification, login rate limiting, logout token revocation, and identity lookup.
 */
@Service
public class AuthService {

    static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password.";

    private final UserRepository userRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final GuardianProfileRepository guardianProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginRateLimiter loginRateLimiter;
    private final TokenDenylist tokenDenylist;
    private final Clock clock;
    private final BusinessMetrics businessMetrics;

    public AuthService(
            UserRepository userRepository,
            TutorProfileRepository tutorProfileRepository,
            GuardianProfileRepository guardianProfileRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LoginRateLimiter loginRateLimiter,
            TokenDenylist tokenDenylist,
            Clock clock,
            BusinessMetrics businessMetrics) {
        this.userRepository = userRepository;
        this.tutorProfileRepository = tutorProfileRepository;
        this.guardianProfileRepository = guardianProfileRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginRateLimiter = loginRateLimiter;
        this.tokenDenylist = tokenDenylist;
        this.clock = clock;
        this.businessMetrics = businessMetrics;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (request.role() == Role.ADMIN) {
            throw new BadRequestException("Self-registration as ADMIN is not allowed.");
        }

        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists.");
        }

        String normalizedPhone = ProfileService.normalizePhone(request.phone());
        String passwordHash = passwordEncoder.encode(request.password());
        User savedUser = userRepository.save(new User(
                request.name().trim(),
                normalizedEmail,
                passwordHash,
                normalizedPhone,
                request.role()));

        if (request.role() == Role.TUTOR) {
            tutorProfileRepository.save(new TutorProfile(savedUser));
        } else if (request.role() == Role.GUARDIAN) {
            guardianProfileRepository.save(new GuardianProfile(savedUser));
        }

        return issueAuthResponse(savedUser);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        try {
            loginRateLimiter.checkAllowed(normalizedEmail);

            User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
            if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
                loginRateLimiter.recordFailure(normalizedEmail);
                throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
            }

            if (user.isSuspended()) {
                throw new DisabledException("Your account has been suspended.");
            }

            loginRateLimiter.clear(normalizedEmail);
            AuthResponse response = issueAuthResponse(user);
            businessMetrics.loginSucceeded();
            return response;
        } catch (BadCredentialsException | DisabledException | TooManyRequestsException ex) {
            businessMetrics.loginFailed();
            throw ex;
        }
    }

    public void logout(Jwt jwt) {
        if (jwt == null) {
            return;
        }
        Instant expiresAt = jwt.getExpiresAt() != null
                ? jwt.getExpiresAt()
                : clock.instant().plusSeconds(jwtService.ttlSeconds());
        tokenDenylist.revoke(jwt.getId(), expiresAt);
    }

    @Transactional(readOnly = true)
    public UserSummary me(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("User not found."));
        return UserSummary.from(user);
    }

    private AuthResponse issueAuthResponse(User user) {
        String token = jwtService.issue(user);
        return new AuthResponse(token, "Bearer", jwtService.ttlSeconds(), UserSummary.from(user));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
