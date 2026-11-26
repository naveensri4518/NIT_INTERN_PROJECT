package com.nexora.service;

import com.nexora.config.AuthProperties;
import com.nexora.dto.admin.UserDtos.UserCreateRequest;
import com.nexora.dto.admin.UserDtos.UserResponse;
import com.nexora.dto.admin.UserDtos.UserUpdateRequest;
import com.nexora.dto.auth.AuthDtos.ChangePasswordRequest;
import com.nexora.dto.auth.AuthDtos.RegisterRequest;
import com.nexora.dto.common.PageResponse;
import com.nexora.entity.Role;
import com.nexora.entity.User;
import com.nexora.enums.RoleCode;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.ConflictException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.RoleRepository;
import com.nexora.repository.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final AuthProperties authProperties;

    public UserService(UserRepository users,
                       RoleRepository roles,
                       PasswordEncoder passwordEncoder,
                       CurrentUserService currentUser,
                       AuditService audit,
                       AuthProperties authProperties) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.currentUser = currentUser;
        this.audit = audit;
        this.authProperties = authProperties;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(Pageable pageable) {
        return PageResponse.from(users.findAll(pageable).map(UserResponse::from));
    }

    /** Administrator-created account. The administrator chooses the roles. */
    @Transactional
    public UserResponse create(UserCreateRequest request) {
        String username = normalizeUsername(request.username());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        requireUnique(username, email);

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(true);
        user.setRoles(resolveRoles(request.roles()));
        User saved = users.save(user);
        audit.record("USER_CREATED", "USER", String.valueOf(saved.getId()),
                "Username " + username + ", roles " + request.roles());
        return UserResponse.from(saved);
    }

    /**
     * Public self-registration. The account is inactive and has no roles. An administrator must approve it and
     * assign a role. The request has no role field, so a caller cannot choose a privileged role.
     */
    @Transactional
    public void register(RegisterRequest request) {
        String username = normalizeUsername(request.username());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        requireUnique(username, email);

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(false);
        User saved = users.save(user);
        audit.record(username, "USER_REGISTERED", "USER", String.valueOf(saved.getId()),
                "Self-registered; awaiting administrator approval");
    }

    @Transactional
    public UserResponse update(Long id, UserUpdateRequest request) {
        User user = users.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User " + id + " was not found."));
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (!email.equalsIgnoreCase(user.getEmail()) && users.existsByEmail(email)) {
            throw new ConflictException("Email " + email + " is already registered.");
        }

        boolean isSelf = user.getUsername().equals(currentUser.current().getUsername());
        if (isSelf && (!request.active() || !hasAdmin(request.roles()))) {
            throw new BusinessRuleException(
                    "You cannot deactivate your own account or remove your own administrator role.");
        }

        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setActive(request.active());
        user.setRoles(resolveRoles(request.roles()));
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
            user.setTokenVersion(user.getTokenVersion() + 1);
        }
        audit.record("USER_UPDATED", "USER", String.valueOf(id),
                "Username " + user.getUsername() + ", roles " + request.roles() + ", active " + request.active());
        return UserResponse.from(user);
    }

    /** Lets a signed-in user change their own password. Every existing session is ended, including this one. */
    @Transactional
    public void changePassword(String username, ChangePasswordRequest request) {
        User user = users.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("The account for this session no longer exists."));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("The current password is incorrect.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("The new password must be different from the current password.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        audit.record(username, "PASSWORD_CHANGED", "USER", String.valueOf(user.getId()), "Password changed by user");
    }

    /** Stamps the sign-in time and clears the failure counter. Called only after credentials are verified. */
    @Transactional
    public User recordSuccessfulLogin(String username) {
        User user = users.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User " + username + " was not found."));
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        return user;
    }

    /**
     * Counts a failed password attempt. After the configured number of failures the account is locked for the
     * configured period. Unknown usernames are ignored, so the lockout does not reveal which accounts exist.
     */
    @Transactional
    public void recordFailedLogin(String username) {
        users.findByUsername(username).ifPresent(user -> {
            Instant now = Instant.now();
            if (user.getLockedUntil() != null && !user.getLockedUntil().isAfter(now)) {
                user.setLockedUntil(null);
                user.setFailedLoginAttempts(0);
            }
            user.setFailedLoginAttempts(user.getFailedLoginAttempts() + 1);
            if (user.getFailedLoginAttempts() >= authProperties.maxFailedAttempts()) {
                user.setLockedUntil(now.plus(authProperties.lockoutMinutes(), ChronoUnit.MINUTES));
                audit.record(username, "ACCOUNT_LOCKED", "USER", String.valueOf(user.getId()),
                        "Locked after " + user.getFailedLoginAttempts() + " failed sign-ins");
            }
        });
    }

    private void requireUnique(String username, String email) {
        if (users.existsByUsername(username)) {
            throw new ConflictException("Username " + username + " is already taken.");
        }
        if (users.existsByEmail(email)) {
            throw new ConflictException("Email " + email + " is already registered.");
        }
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean hasAdmin(Set<RoleCode> codes) {
        return codes.contains(RoleCode.ADMIN);
    }

    private Set<Role> resolveRoles(Set<RoleCode> codes) {
        Set<Role> resolved = new HashSet<>();
        for (RoleCode code : codes) {
            resolved.add(roles.findByCode(code)
                    .orElseThrow(() -> new ResourceNotFoundException("Role " + code + " is not configured.")));
        }
        return resolved;
    }
}
