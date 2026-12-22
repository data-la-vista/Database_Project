package com.alexu.dispatch.service;

import com.alexu.dispatch.auth.JwtService;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.dto.AuthDtos;
import com.alexu.dispatch.exception.BadRequestException;
import com.alexu.dispatch.exception.ConflictException;
import com.alexu.dispatch.exception.ForbiddenException;
import com.alexu.dispatch.exception.UnauthorizedException;
import com.alexu.dispatch.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthDtos.AuthResponse signup(AuthDtos.SignupRequest request) {
        if (request.role() == Role.ADMIN) {
            throw new ForbiddenException("ADMIN accounts cannot be registered via signup; they come from seed data.");
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (request.role() == Role.CITIZEN) {
            if (request.phoneNumber() == null || request.phoneNumber().isBlank()) {
                throw new BadRequestException("phoneNumber is required for CITIZEN signup.");
            }
        }

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists.");
        }

        String hash = passwordEncoder.encode(request.password());
        long userId = userRepository.insertUser(
                request.role(),
                request.fullName().trim(),
                normalizedEmail,
                hash
        );

        if (request.role() == Role.CITIZEN) {
            userRepository.insertCitizen(userId, request.phoneNumber().trim());
        } else {
            userRepository.insertOperator(userId);
        }

        String token = jwtService.generateToken(userId, normalizedEmail, request.role());
        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationMs(),
                new AuthDtos.UserSummary(userId, request.fullName().trim(), normalizedEmail, request.role())
        );
    }

    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        UserRepository.UserRow user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password."));

        if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
            throw new UnauthorizedException("Invalid email or password.");
        }

        String token = jwtService.generateToken(user.id(), user.email(), user.role());
        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationMs(),
                new AuthDtos.UserSummary(user.id(), user.fullName(), user.email(), user.role())
        );
    }
}
