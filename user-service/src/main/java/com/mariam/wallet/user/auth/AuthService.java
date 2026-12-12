package com.mariam.wallet.user.auth;

import com.mariam.wallet.user.api.dto.AuthResponse;
import com.mariam.wallet.user.api.dto.LoginRequest;
import com.mariam.wallet.user.api.dto.RegisterRequest;
import com.mariam.wallet.user.api.dto.UserResponse;
import com.mariam.wallet.user.domain.User;
import com.mariam.wallet.user.domain.UserRepository;
import com.mariam.wallet.user.error.EmailAlreadyUsedException;
import com.mariam.wallet.user.error.InvalidCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyUsedException(email);
        }
        User user = new User(email, request.fullName().trim(), passwordEncoder.encode(request.password()));
        return UserResponse.from(users.save(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = users.findByEmailIgnoreCase(request.email().trim())
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                // Same error for "unknown email" and "wrong password" so attackers can't probe emails
                .orElseThrow(InvalidCredentialsException::new);
        return new AuthResponse(jwtService.issueToken(user), "Bearer", jwtService.ttlSeconds(), UserResponse.from(user));
    }
}
