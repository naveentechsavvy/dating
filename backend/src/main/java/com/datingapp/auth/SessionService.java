package com.datingapp.auth;

import org.springframework.stereotype.Service;

import java.util.UUID;

/** Session control for other modules (account deactivation and deletion, admin suspensions). */
@Service
public class SessionService {

    private final TokenService tokens;

    SessionService(TokenService tokens) {
        this.tokens = tokens;
    }

    /** Signs the user out on every device. Access tokens already issued expire within 15 minutes. */
    public void endAllSessions(UUID userId) {
        tokens.revokeAllSessions(userId);
    }
}
