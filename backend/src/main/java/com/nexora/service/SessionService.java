package com.nexora.service;

import com.nexora.entity.RevokedToken;
import com.nexora.entity.User;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.RevokedTokenRepository;
import com.nexora.repository.UserRepository;
import io.jsonwebtoken.Claims;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Token revocation for logout. Revoked IDs are purged once the token would have expired anyway. */
@Service
public class SessionService {

    private final RevokedTokenRepository revokedTokens;
    private final UserRepository users;

    public SessionService(RevokedTokenRepository revokedTokens, UserRepository users) {
        this.revokedTokens = revokedTokens;
        this.users = users;
    }

    @Transactional
    public void revoke(Claims claims) {
        User user = users.findByUsername(claims.getSubject())
                .orElseThrow(() -> new ResourceNotFoundException("The account for this session no longer exists."));
        RevokedToken revoked = new RevokedToken();
        revoked.setJti(claims.getId());
        revoked.setUser(user);
        revoked.setRevokedAt(Instant.now());
        revoked.setExpiresAt(claims.getExpiration().toInstant());
        revokedTokens.save(revoked);
    }

    @Scheduled(cron = "0 17 * * * *")
    @Transactional
    public void purgeExpiredRevocations() {
        revokedTokens.deleteExpired(Instant.now());
    }
}
