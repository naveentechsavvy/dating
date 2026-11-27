package com.datingapp.user;

import java.time.Instant;
import java.util.UUID;

/** Read-only view of an account, shared with other modules. Never contains credentials. */
public record UserAccount(UUID id, String email, String phone, UserStatus status,
                          Instant emailVerifiedAt, Instant phoneVerifiedAt, Instant createdAt) {
}
