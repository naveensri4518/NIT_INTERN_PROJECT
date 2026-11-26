package com.nexora.dto.auth;

import com.nexora.entity.Role;
import com.nexora.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Comparator;
import java.util.List;

public final class AuthDtos {

    /** Password policy: 10 to 200 characters with at least one letter and one digit. */
    public static final String PASSWORD_REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{10,200}$";
    public static final String PASSWORD_MESSAGE =
            "must be 10 to 200 characters and include at least one letter and one digit";

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank @Size(max = 50) String username,
            @NotBlank @Size(max = 200) String password) {
    }

    public record LoginResponse(
            String accessToken,
            String tokenType,
            long expiresInSeconds,
            CurrentUserResponse user) {
    }

    public record CurrentUserResponse(
            Long id,
            String username,
            String fullName,
            String email,
            List<String> roles) {

        public static CurrentUserResponse from(User user) {
            List<String> roles = user.getRoles().stream()
                    .map(Role::getCode)
                    .map(Enum::name)
                    .sorted(Comparator.naturalOrder())
                    .toList();
            return new CurrentUserResponse(user.getId(), user.getUsername(), user.getFullName(), user.getEmail(), roles);
        }
    }

    /**
     * Public self-registration. The body has no role field, and the server ignores any role a caller sends.
     * New accounts are inactive and get no role until an administrator approves them.
     */
    public record RegisterRequest(
            @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "^[a-z0-9._-]+$",
                    message = "may contain lowercase letters, digits, dot, underscore and hyphen") String username,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String password) {
    }

    public record RegistrationResponse(String message) {
    }

    public record ChangePasswordRequest(
            @NotBlank @Size(max = 200) String currentPassword,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String newPassword) {
    }
}
