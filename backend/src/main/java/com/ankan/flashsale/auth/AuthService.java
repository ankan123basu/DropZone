package com.ankan.flashsale.auth;

import com.ankan.flashsale.common.error.ApiException;
import com.ankan.flashsale.common.error.ErrorCode;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Registration and login.
 *
 * <p>The methods are deliberately not transactional. BCrypt is slow by design, and a transaction around it would
 * hold a database connection for that whole time. Each repository call has its own short transaction instead.
 */
@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final Clock clock;
    private final String hashForUnknownUsers;

    public AuthService(
            UserRepository users, PasswordEncoder passwordEncoder, TokenService tokenService, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.clock = clock;
        this.hashForUnknownUsers = passwordEncoder.encode("no user has this password");
    }

    public TokenResponse register(RegisterRequest request) {
        String email = normalize(request.email());
        if (users.existsByEmail(email)) {
            throw emailTaken();
        }
        User user;
        try {
            user = users.save(new User(
                    email, passwordEncoder.encode(request.password()), Role.USER, clock.instant()));
        } catch (DataIntegrityViolationException ex) {
            // Two sign-ups with one email can both pass the check above. The UNIQUE constraint stops the second.
            throw emailTaken();
        }
        return tokenService.issue(user.getId(), user.getRole());
    }

    public TokenResponse login(LoginRequest request) {
        Optional<User> user = users.findByEmail(normalize(request.email()));
        // Compare a hash even when the user does not exist. Otherwise the faster reply would reveal which emails
        // have accounts.
        boolean matches = passwordEncoder.matches(
                request.password(), user.map(User::getPasswordHash).orElse(hashForUnknownUsers));
        if (user.isEmpty() || !matches) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Wrong email or password.");
        }
        return tokenService.issue(user.get().getId(), user.get().getRole());
    }

    /** Without this, A@x.com and a@x.com would be two accounts. Locale.ROOT avoids Turkish i/I surprises. */
    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static ApiException emailTaken() {
        return new ApiException(ErrorCode.EMAIL_TAKEN, "An account with this email already exists.");
    }
}
