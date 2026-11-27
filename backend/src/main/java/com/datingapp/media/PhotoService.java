package com.datingapp.media;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.datingapp.matching.VisibilityPolicy;

import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Profile photos: upload, delete, reorder, and access-checked content.
 */
@Service
public class PhotoService {

    private static final int UPLOADS_PER_HOUR = 30;

    private final PhotoRepository photos;
    private final com.datingapp.common.ratelimit.RateLimiter rateLimiter;
    private final ObjectStorage storage;
    private final ImageSanitizer sanitizer;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final VisibilityPolicy visibility;
    private final Clock clock;

    PhotoService(PhotoRepository photos, ObjectStorage storage, ImageSanitizer sanitizer,
                 ApplicationEventPublisher events, TransactionTemplate transaction, VisibilityPolicy visibility,
                 com.datingapp.common.ratelimit.RateLimiter rateLimiter, Clock clock) {
        this.rateLimiter = rateLimiter;
        this.photos = photos;
        this.storage = storage;
        this.sanitizer = sanitizer;
        this.events = events;
        this.transaction = transaction;
        this.visibility = visibility;
        this.clock = clock;
    }

    /** Public view of a photo. {@code url} is relative to the API host and requires the bearer token. */
    public record PhotoView(UUID id, int position, boolean primary, String url, Integer width, Integer height,
                            String moderationStatus, String privacy) {

        static PhotoView from(Photo p) {
            return new PhotoView(p.getId(), p.getPosition(), p.isPrimary(), "/api/v1/photos/" + p.getId(),
                    p.getWidth(), p.getHeight(), p.getModerationStatus(), p.getPrivacy());
        }
    }

    public record PhotoContent(byte[] bytes, String contentType) {
    }

    @Transactional(readOnly = true)
    public List<PhotoView> listPhotos(UUID userId) {
        return photos.findByUserIdOrderByPositionAsc(userId).stream().map(PhotoView::from).toList();
    }

    @Transactional(readOnly = true)
    public long countPhotos(UUID userId) {
        return photos.countByUserId(userId);
    }

    /**
     * Sanitises and stores the image, then appends it after the existing photos. The image is processed and
     * uploaded outside the database transaction; if the insert then fails, the stored object is removed.
     */
    public List<PhotoView> upload(UUID userId, byte[] content) {
        rateLimiter.consume("photo-upload", userId.toString(), UPLOADS_PER_HOUR, java.time.Duration.ofHours(1));
        if (photos.countByUserId(userId) >= Photo.MAX_PER_USER) {
            throw new ApiException(ErrorCode.PHOTO_LIMIT_REACHED);
        }
        ImageSanitizer.SanitizedImage image = sanitizer.sanitize(content);
        UUID photoId = UUID.randomUUID();
        String key = "photos/" + userId + "/" + photoId + ".jpg";
        storage.put(key, image.bytes(), ImageSanitizer.OUTPUT_CONTENT_TYPE);
        try {
            return transaction.execute(status -> {
                long count = photos.countByUserId(userId);
                if (count >= Photo.MAX_PER_USER) {
                    throw new ApiException(ErrorCode.PHOTO_LIMIT_REACHED);
                }
                photos.save(new Photo(photoId, userId, key, ImageSanitizer.OUTPUT_CONTENT_TYPE,
                        image.bytes().length, image.width(), image.height(), (int) count, clock.instant()));
                photos.flush();
                events.publishEvent(new PhotosChangedEvent(userId));
                return listPhotos(userId);
            });
        } catch (RuntimeException e) {
            storage.deleteQuietly(key);
            throw e;
        }
    }

    /** Deletes a photo and closes the gap in positions. The stored object is removed after commit. */
    @Transactional
    public List<PhotoView> delete(UUID userId, UUID photoId) {
        Photo photo = photos.findByIdAndUserId(photoId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        String key = photo.getObjectKey();
        photos.delete(photo);
        photos.flush();
        List<UUID> remaining = photos.findByUserIdOrderByPositionAsc(userId).stream().map(Photo::getId).toList();
        applyOrder(userId, remaining);
        events.publishEvent(new PhotosChangedEvent(userId));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.deleteQuietly(key);
            }
        });
        return listPhotos(userId);
    }

    /** Sets a new order. {@code orderedIds} must contain each of the user's photos exactly once; the first is primary. */
    @Transactional
    public List<PhotoView> reorder(UUID userId, List<UUID> orderedIds) {
        Set<UUID> current = photos.findByUserIdOrderByPositionAsc(userId).stream()
                .map(Photo::getId).collect(Collectors.toSet());
        if (orderedIds.size() != current.size() || !current.equals(new HashSet<>(orderedIds))) {
            throw new ValidationException(new ApiError.FieldViolation("photoIds",
                    "List each of your photos exactly once."));
        }
        applyOrder(userId, orderedIds);
        events.publishEvent(new PhotosChangedEvent(userId));
        return listPhotos(userId);
    }

    public enum PhotoPrivacy { PUBLIC, MATCHES_ONLY }

    public enum ModerationStatus { PENDING, APPROVED, REJECTED }

    // --- moderation (admin module) ---

    /** All of a user's photos, including rejected ones, for moderators. */
    @Transactional(readOnly = true)
    public List<PhotoView> listForModeration(UUID userId) {
        return listPhotos(userId);
    }

    /** Photo bytes for moderators, without the user-facing visibility rules. */
    @Transactional(readOnly = true)
    public PhotoContent contentForModeration(UUID photoId) {
        Photo photo = photos.findById(photoId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return new PhotoContent(storage.get(photo.getObjectKey()), photo.getContentType());
    }

    /** Approves or rejects a photo. Rejected photos are hidden from everyone but their owner. Returns the owner. */
    @Transactional
    public UUID moderate(UUID photoId, ModerationStatus status) {
        Photo photo = photos.findById(photoId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        photos.updateModeration(photoId, status.name());
        return photo.getUserId();
    }

    /** {@code MATCHES_ONLY} photos are shown only to people the owner has matched with. */
    @Transactional
    public List<PhotoView> setPrivacy(UUID userId, UUID photoId, PhotoPrivacy privacy) {
        if (photos.updatePrivacy(userId, photoId, privacy.name()) == 0) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return listPhotos(userId);
    }

    /**
     * Photos other people may see, per owner, in display order: rejected photos are left out, and
     * "matches only" photos are included only for owners in {@code matchedOwnerIds}. The caller must already
     * have checked that the viewer may see each owner ({@link VisibilityPolicy}).
     */
    @Transactional(readOnly = true)
    public Map<UUID, List<PhotoView>> shareablePhotos(Collection<UUID> ownerIds, Set<UUID> matchedOwnerIds) {
        if (ownerIds.isEmpty()) {
            return Map.of();
        }
        return photos.findByUserIdInOrderByPositionAsc(ownerIds).stream()
                .filter(p -> !p.isRejected())
                .filter(p -> !p.isMatchesOnly() || matchedOwnerIds.contains(p.getUserId()))
                .collect(Collectors.groupingBy(Photo::getUserId, LinkedHashMap::new,
                        Collectors.mapping(PhotoView::from, Collectors.toList())));
    }

    /**
     * Returns the image bytes if {@code requesterId} may see the photo: always for the owner; for anyone
     * else only if the owner is visible to them ({@link VisibilityPolicy}), the photo is not rejected, and a
     * "matches only" photo requires an active match. Anything else is reported as not found, so the
     * photo's existence is not revealed.
     */
    @Transactional(readOnly = true)
    public PhotoContent getContent(UUID requesterId, UUID photoId) {
        Photo photo = photos.findById(photoId)
                .filter(p -> p.getUserId().equals(requesterId) || isShareableWith(p, requesterId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return new PhotoContent(storage.get(photo.getObjectKey()), photo.getContentType());
    }

    private boolean isShareableWith(Photo photo, UUID viewerId) {
        if (photo.isRejected()) {
            return false;
        }
        return visibility.access(viewerId, photo.getUserId())
                .filter(access -> !photo.isMatchesOnly() || access.matched())
                .isPresent();
    }

    private void applyOrder(UUID userId, List<UUID> orderedIds) {
        photos.clearPrimary(userId);
        for (int i = 0; i < orderedIds.size(); i++) {
            photos.updatePosition(userId, orderedIds.get(i), (short) i);
        }
        photos.markFirstAsPrimary(userId);
    }
}
