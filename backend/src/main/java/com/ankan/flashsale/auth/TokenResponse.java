package com.ankan.flashsale.auth;

import java.util.UUID;

public record TokenResponse(String accessToken, String tokenType, long expiresInSeconds, UUID userId, Role role) {
}
