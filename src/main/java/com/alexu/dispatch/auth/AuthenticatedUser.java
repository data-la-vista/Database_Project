package com.alexu.dispatch.auth;

public record AuthenticatedUser(
        long userId,
        String email,
        Role role
) {
}
