package com.datingapp.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_interests")
@IdClass(UserInterest.Key.class)
class UserInterest {

    @Id
    private UUID userId;

    @Id
    private Long interestId;

    @Column(updatable = false)
    private Instant createdAt;

    protected UserInterest() {
    }

    UserInterest(UUID userId, Long interestId, Instant createdAt) {
        this.userId = userId;
        this.interestId = interestId;
        this.createdAt = createdAt;
    }

    record Key(UUID userId, Long interestId) implements Serializable {
    }
}
