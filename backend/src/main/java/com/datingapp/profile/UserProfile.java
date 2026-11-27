package com.datingapp.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Profile basics. The {@code location} (PostGIS geography) column is not mapped; it is read and written
 * with native queries in {@link UserProfileRepository}. The verification columns ({@code is_verified},
 * {@code verified_at}) are written only by the verification module and are deliberately not mapped here.
 */
@Entity
@Table(name = "user_profiles")
class UserProfile {

    @Id
    private UUID userId;

    private String displayName;
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    private Gender gender;

    private String bio;
    private String education;
    private String profession;

    @Enumerated(EnumType.STRING)
    private RelationshipGoal relationshipGoal;

    // PUBLIC, MATCHES_ONLY (hidden from discovery; matches still see it) or HIDDEN.
    private String visibility = "PUBLIC";
    private boolean showAge = true;
    private boolean showDistance = true;
    private boolean showActivity = true;

    private String city;
    private Instant locationUpdatedAt;
    private Instant profileCompletedAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private long version;

    protected UserProfile() {
    }

    UserProfile(UUID userId) {
        this.userId = userId;
    }

    void updateBasics(String displayName, LocalDate birthDate, Gender gender, String bio, String education,
                      String profession, RelationshipGoal relationshipGoal) {
        this.displayName = displayName;
        this.birthDate = birthDate;
        this.gender = gender;
        this.bio = bio;
        this.education = education;
        this.profession = profession;
        this.relationshipGoal = relationshipGoal;
    }

    void updateCity(String city, Instant now) {
        this.city = city;
        this.locationUpdatedAt = now;
    }

    void updatePrivacy(String visibility, boolean showAge, boolean showDistance, boolean showActivity) {
        this.visibility = visibility;
        this.showAge = showAge;
        this.showDistance = showDistance;
        this.showActivity = showActivity;
    }

    void setCompleted(boolean complete, Instant now) {
        if (complete && profileCompletedAt == null) {
            profileCompletedAt = now;
        } else if (!complete) {
            profileCompletedAt = null;
        }
    }

    UUID getUserId() {
        return userId;
    }

    String getDisplayName() {
        return displayName;
    }

    LocalDate getBirthDate() {
        return birthDate;
    }

    Gender getGender() {
        return gender;
    }

    String getBio() {
        return bio;
    }

    String getEducation() {
        return education;
    }

    String getProfession() {
        return profession;
    }

    RelationshipGoal getRelationshipGoal() {
        return relationshipGoal;
    }

    String getCity() {
        return city;
    }

    Instant getLocationUpdatedAt() {
        return locationUpdatedAt;
    }

    String getVisibility() {
        return visibility;
    }

    boolean isShowAge() {
        return showAge;
    }

    boolean isShowDistance() {
        return showDistance;
    }

    boolean isShowActivity() {
        return showActivity;
    }

    Instant getProfileCompletedAt() {
        return profileCompletedAt;
    }
}
