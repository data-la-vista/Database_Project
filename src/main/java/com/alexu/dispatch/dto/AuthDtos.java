package com.alexu.dispatch.dto;

import com.alexu.dispatch.auth.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record SignupRequest(
            @NotBlank(message = "fullName is required")
            @Size(max = 100, message = "fullName must be at most 100 characters")
            String fullName,

            @NotBlank(message = "email is required")
            @Email(message = "email must be a valid email address")
            @Size(max = 100, message = "email must be at most 100 characters")
            String email,

            @NotBlank(message = "password is required")
            @Size(min = 6, max = 72, message = "password must be between 6 and 72 characters")
            String password,

            @NotNull(message = "role is required (CITIZEN or OPERATOR)")
            Role role,

            @Size(max = 100, message = "phoneNumber must be at most 100 characters")
            String phoneNumber
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "email is required")
            @Email(message = "email must be a valid email address")
            String email,

            @NotBlank(message = "password is required")
            String password
    ) {
    }

    public record UserSummary(
            long id,
            String fullName,
            String email,
            Role role
    ) {
    }

    public record AuthResponse(
            String token,
            String tokenType,
            long expiresInMs,
            UserSummary user
    ) {
    }
}
