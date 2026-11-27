package com.datingapp.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/** Account and credentials. Internal to the user module; other modules use {@link UserService}. */
@Entity
@Table(name = "users")
class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String email;

    @Column(name = "phone_e164")
    private String phoneE164;

    private String passwordHash;
    private Instant emailVerifiedAt;
    private Instant phoneVerifiedAt;

    @Enumerated(EnumType.STRING)
    private UserStatus status = UserStatus.PENDING_VERIFICATION;

    private Instant lastLoginAt;
    private Instant deactivatedAt;
    private Instant deletedAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private long version;

    protected User() {
    }

    User(ContactIdentifier identifier, String passwordHash) {
        if (identifier.type() == ContactIdentifier.Type.EMAIL) {
            this.email = identifier.value();
        } else {
            this.phoneE164 = identifier.value();
        }
        this.passwordHash = passwordHash;
    }

    void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    void markVerified(ContactIdentifier.Type channel, Instant now) {
        if (channel == ContactIdentifier.Type.EMAIL) {
            emailVerifiedAt = now;
        } else {
            phoneVerifiedAt = now;
        }
        if (status == UserStatus.PENDING_VERIFICATION) {
            status = UserStatus.ACTIVE;
        }
    }

    void deactivate(Instant now) {
        status = UserStatus.DEACTIVATED;
        deactivatedAt = now;
    }

    void moderate(UserStatus newStatus) {
        status = newStatus;
    }

    /** Signing in again reactivates a self-deactivated account. */
    void recordLogin(Instant now) {
        lastLoginAt = now;
        if (status == UserStatus.DEACTIVATED) {
            status = UserStatus.ACTIVE;
            deactivatedAt = null;
        }
    }

    UserAccount toAccount() {
        return new UserAccount(id, email, phoneE164, status, emailVerifiedAt, phoneVerifiedAt, createdAt);
    }

    UUID getId() {
        return id;
    }

    String getPasswordHash() {
        return passwordHash;
    }

    UserStatus getStatus() {
        return status;
    }
}
