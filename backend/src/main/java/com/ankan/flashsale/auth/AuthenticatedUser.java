package com.ankan.flashsale.auth;

import java.util.UUID;
import org.springframework.security.core.AuthenticatedPrincipal;

/** The logged-in user, as read from a verified access token. */
public record AuthenticatedUser(UUID id, Role role) implements AuthenticatedPrincipal {

    @Override
    public String getName() {
        return id.toString();
    }
}
