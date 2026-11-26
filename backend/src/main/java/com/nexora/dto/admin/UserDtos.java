package com.nexora.dto.admin;

import com.nexora.entity.Role;
import com.nexora.entity.User;
import com.nexora.enums.RoleCode;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserCreateRequest(
            @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "^[a-z0-9._-]+$") String username,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Pattern(regexp = com.nexora.dto.auth.AuthDtos.PASSWORD_REGEX,
                    message = com.nexora.dto.auth.AuthDtos.PASSWORD_MESSAGE) String password,
            @NotEmpty Set<RoleCode> roles) {
    }

    /**
     * Password is optional. When null or blank, the existing password is kept. Setting a password ends the user's
     * existing sessions.
     */
    public record UserUpdateRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Email @Size(max = 255) String email,
            @Pattern(regexp = com.nexora.dto.auth.AuthDtos.PASSWORD_REGEX,
                    message = com.nexora.dto.auth.AuthDtos.PASSWORD_MESSAGE) String password,
            @NotEmpty Set<RoleCode> roles,
            @NotNull Boolean active) {
    }

    public record UserResponse(
            Long id,
            String username,
            String fullName,
            String email,
            boolean active,
            List<String> roles,
            Instant lastLoginAt) {

        public static UserResponse from(User user) {
            List<String> roles = user.getRoles().stream()
                    .map(Role::getCode)
                    .map(Enum::name)
                    .sorted()
                    .toList();
            return new UserResponse(
                    user.getId(),
                    user.getUsername(),
                    user.getFullName(),
                    user.getEmail(),
                    user.isActive(),
                    roles,
                    user.getLastLoginAt());
        }
    }
}
