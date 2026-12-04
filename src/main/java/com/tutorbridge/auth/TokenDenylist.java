package com.tutorbridge.auth;

import java.time.Clock;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tracks revoked JWT identifiers until expiry to enforce server-side logout.
 */
@Service
public class TokenDenylist {

    private final RevokedTokenRepository revokedTokenRepository;
    private final Clock clock;

    public TokenDenylist(RevokedTokenRepository revokedTokenRepository, Clock clock) {
        this.revokedTokenRepository = revokedTokenRepository;
        this.clock = clock;
    }

    @Transactional
    public void revoke(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        if (!revokedTokenRepository.existsByJti(jti)) {
            Instant effectiveExpiry = expiresAt != null ? expiresAt : clock.instant().plusSeconds(3600);
            revokedTokenRepository.save(new RevokedToken(jti, effectiveExpiry));
        }
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String jti) {
        return jti != null && !jti.isBlank() && revokedTokenRepository.existsByJti(jti);
    }

    @Scheduled(fixedRate = 3_600_000L)
    @Transactional
    public long purgeExpired() {
        return revokedTokenRepository.deleteByExpiresAtBefore(clock.instant());
    }
}
