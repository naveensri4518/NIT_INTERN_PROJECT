package com.nexora.security;

import com.nexora.entity.Role;
import com.nexora.entity.User;
import com.nexora.repository.RevokedTokenRepository;
import com.nexora.repository.UserRepository;
import io.jsonwebtoken.Claims;
import java.util.List;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns verified token claims into an Authentication. This runs on every authenticated request and checks:
 * the token has not been revoked by logout, the account still exists and is active, and the token version still
 * matches (so a password change ends old sessions). Roles are read from the database, never from the token.
 */
@Component
public class SessionAuthenticator {

    private final UserRepository users;
    private final RevokedTokenRepository revokedTokens;

    public SessionAuthenticator(UserRepository users, RevokedTokenRepository revokedTokens) {
        this.users = users;
        this.revokedTokens = revokedTokens;
    }

    @Transactional(readOnly = true)
    public Authentication authenticate(Claims claims) {
        if (claims.getId() == null || revokedTokens.existsById(claims.getId())) {
            throw new BadCredentialsException("This session has been signed out.");
        }
        User user = users.findByUsername(claims.getSubject())
                .orElseThrow(() -> new BadCredentialsException("The account for this session no longer exists."));
        if (!user.isActive()) {
            throw new DisabledException("The account has been disabled.");
        }
        Integer tokenVersion = claims.get(JwtTokenProvider.TOKEN_VERSION_CLAIM, Integer.class);
        if (tokenVersion == null || tokenVersion != user.getTokenVersion()) {
            throw new BadCredentialsException("This session is no longer valid. Please sign in again.");
        }
        List<GrantedAuthority> authorities = user.getRoles().stream()
                .map(Role::getCode)
                .map(code -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + code.name()))
                .toList();
        return new UsernamePasswordAuthenticationToken(user.getUsername(), null, authorities);
    }
}
