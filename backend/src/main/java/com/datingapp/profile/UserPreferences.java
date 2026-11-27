package com.datingapp.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Who the user wants to see in discovery. */
@Entity
@Table(name = "user_preferences")
class UserPreferences {

    @Id
    private UUID userId;

    private short minAge;
    private short maxAge;
    private int maxDistanceKm;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "varchar(20)[]")
    private String[] interestedIn;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "varchar(30)[]")
    private String[] relationshipGoals;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected UserPreferences() {
    }

    UserPreferences(UUID userId) {
        this.userId = userId;
    }

    void update(int minAge, int maxAge, int maxDistanceKm, Collection<Gender> interestedIn,
                Collection<RelationshipGoal> relationshipGoals) {
        this.minAge = (short) minAge;
        this.maxAge = (short) maxAge;
        this.maxDistanceKm = maxDistanceKm;
        this.interestedIn = interestedIn.stream().map(Enum::name).sorted().toArray(String[]::new);
        this.relationshipGoals = relationshipGoals.stream().map(Enum::name).sorted().toArray(String[]::new);
    }

    int getMinAge() {
        return minAge;
    }

    int getMaxAge() {
        return maxAge;
    }

    int getMaxDistanceKm() {
        return maxDistanceKm;
    }

    List<Gender> getInterestedIn() {
        return Arrays.stream(interestedIn).map(Gender::valueOf).toList();
    }

    List<RelationshipGoal> getRelationshipGoals() {
        return Arrays.stream(relationshipGoals).map(RelationshipGoal::valueOf).toList();
    }
}
