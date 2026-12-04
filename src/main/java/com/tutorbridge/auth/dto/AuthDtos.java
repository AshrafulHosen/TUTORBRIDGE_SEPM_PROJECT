package com.tutorbridge.auth.dto;

import com.tutorbridge.auth.StrongPassword;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request and response DTO records for authentication endpoints.
 */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "Name is required")
            @Size(max = 120, message = "Name must be at most 120 characters")
            String name,
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            @Size(max = 255, message = "Email must be at most 255 characters")
            String email,
            @NotBlank(message = "Password is required")
            @StrongPassword
            String password,
            @NotBlank(message = "Phone number is required")
            String phone,
            @NotNull(message = "Role is required")
            Role role) {
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email,
            @NotBlank(message = "Password is required")
            String password) {
    }

    public record UserSummary(
            Long id,
            String name,
            String email,
            String phone,
            Role role,
            UserStatus status) {
        public static UserSummary from(User user) {
            return new UserSummary(
                    user.getId(),
                    user.getName(),
                    user.getEmail(),
                    user.getPhone(),
                    user.getRole(),
                    user.getStatus());
        }
    }

    public record AuthResponse(
            String token,
            String tokenType,
            long expiresIn,
            UserSummary user) {
    }
}
