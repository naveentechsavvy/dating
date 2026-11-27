package com.datingapp.media;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * A profile photo. Positions are contiguous (0..n-1) and position 0 is always the primary photo.
 * Privacy and moderation columns keep their defaults here (PUBLIC, PENDING); later phases change them.
 */
@Entity
@Table(name = "user_photos")
class Photo {

    static final int MAX_PER_USER = 6;

    @Id
    private UUID id;

    private UUID userId;
    private String objectKey;
    private String contentType;
    private long sizeBytes;
    private Integer width;
    private Integer height;
    private short position;

    @Column(name = "is_primary")
    private boolean primary;

    @Column(updatable = false)
    private String moderationStatus;

    // PUBLIC or MATCHES_ONLY.
    private String privacy;

    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected Photo() {
    }

    Photo(UUID id, UUID userId, String objectKey, String contentType, long sizeBytes, int width, int height,
          int position, Instant now) {
        this.id = id;
        this.userId = userId;
        this.objectKey = objectKey;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.width = width;
        this.height = height;
        this.position = (short) position;
        this.primary = position == 0;
        this.moderationStatus = "PENDING";
        this.privacy = "PUBLIC";
        this.createdAt = now;
    }

    UUID getId() {
        return id;
    }

    UUID getUserId() {
        return userId;
    }

    String getObjectKey() {
        return objectKey;
    }

    String getContentType() {
        return contentType;
    }

    Integer getWidth() {
        return width;
    }

    Integer getHeight() {
        return height;
    }

    int getPosition() {
        return position;
    }

    boolean isPrimary() {
        return primary;
    }

    String getPrivacy() {
        return privacy;
    }

    boolean isMatchesOnly() {
        return "MATCHES_ONLY".equals(privacy);
    }

    boolean isRejected() {
        return "REJECTED".equals(moderationStatus);
    }

    String getModerationStatus() {
        return moderationStatus;
    }
}
