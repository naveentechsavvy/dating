package com.datingapp.verification;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.media.ImageSanitizer;
import com.datingapp.media.ObjectStorage;
import com.datingapp.media.PhotoService;
import com.datingapp.notification.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Photo verification: the user takes a selfie and a moderator compares it with their profile photos.
 *
 * <p>This is a <strong>manual review</strong>. The selfie alone proves nothing (it could be a photo of a
 * photo), so the app never claims liveness. The {@code liveness_*} columns stay empty until a real liveness
 * provider is integrated.
 */
@Service
public class VerificationService {

    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED }

    private final VerificationRepository repository;
    private final ImageSanitizer sanitizer;
    private final ObjectStorage storage;
    private final PhotoService photos;
    private final NotificationService notifications;
    private final Clock clock;

    VerificationService(VerificationRepository repository, ImageSanitizer sanitizer, ObjectStorage storage,
                        PhotoService photos, NotificationService notifications, Clock clock) {
        this.repository = repository;
        this.sanitizer = sanitizer;
        this.storage = storage;
        this.photos = photos;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** {@code status} is null when the user never asked to be verified. */
    public record VerificationStatus(boolean verified, Status status, String rejectionReason, Instant submittedAt,
                                     Instant reviewedAt) {
    }

    public record ReviewItem(UUID requestId, UUID userId, Status status, String rejectionReason, Instant submittedAt,
                             Instant reviewedAt, UUID reviewedBy) {
    }

    @Transactional(readOnly = true)
    public VerificationStatus status(UUID userId) {
        boolean verified = repository.isVerified(userId);
        return repository.latestFor(userId)
                .map(r -> new VerificationStatus(verified, Status.valueOf(r.status()), r.rejectionReason(),
                        r.createdAt(), r.reviewedAt()))
                .orElse(new VerificationStatus(verified, null, null, null, null));
    }

    /** Stores the selfie (re-encoded, metadata removed) and queues it for a moderator. */
    @Transactional
    public VerificationStatus submit(UUID userId, byte[] selfie) {
        if (photos.countPhotos(userId) == 0) {
            throw new ApiException(ErrorCode.PROFILE_INCOMPLETE, "Add a profile photo first, so a moderator has "
                    + "something to compare your selfie with.");
        }
        if (repository.isVerified(userId)) {
            throw new ApiException(ErrorCode.ALREADY_VERIFIED);
        }
        if (repository.hasPending(userId)) {
            throw new ApiException(ErrorCode.VERIFICATION_PENDING);
        }
        ImageSanitizer.SanitizedImage image = sanitizer.sanitize(selfie);
        UUID id = UUID.randomUUID();
        String key = "verification/" + userId + "/" + id + ".jpg";
        storage.put(key, image.bytes(), ImageSanitizer.OUTPUT_CONTENT_TYPE);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    storage.deleteQuietly(key);
                }
            }
        });
        repository.insert(id, userId, key, clock.instant());
        return status(userId);
    }

    // ------------------------------------------------------------------ moderation (admin module)

    @Transactional(readOnly = true)
    public List<ReviewItem> queue(Status status, int limit, int offset) {
        return repository.byStatus(status.name(), limit, offset).stream().map(VerificationService::toItem).toList();
    }

    @Transactional(readOnly = true)
    public int count(Status status) {
        return repository.countByStatus(status.name());
    }

    @Transactional(readOnly = true)
    public ReviewItem get(UUID requestId) {
        return repository.findById(requestId).map(VerificationService::toItem)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public byte[] selfie(UUID requestId) {
        return storage.get(repository.findById(requestId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND)).selfieKey());
    }

    /** Approves or rejects a pending request and tells the user. A rejection needs a reason the user will see. */
    @Transactional
    public ReviewItem decide(UUID adminId, UUID requestId, boolean approve, String reason) {
        VerificationRepository.Request request = repository.findById(requestId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        String status = approve ? "APPROVED" : "REJECTED";
        if (!repository.decide(requestId, status, approve ? null : reason, adminId, now)) {
            throw new ApiException(ErrorCode.CONFLICT, "This request was already reviewed.");
        }
        if (approve) {
            repository.setVerified(request.userId(), true, now);
        }
        notifications.notify(request.userId(), NotificationService.Type.VERIFICATION_UPDATE,
                approve ? "You're verified" : "Verification not approved",
                approve ? "Your profile now shows the verified badge."
                        : "Reason: " + reason + " You can try again with a new selfie.",
                Map.of());
        return get(requestId);
    }

    /** Removes all requests and selfies of a user (account deletion). */
    @Transactional
    public List<String> deleteAllFor(UUID userId) {
        List<String> keys = repository.selfieKeysOf(userId);
        repository.deleteAllFor(userId);
        return keys;
    }

    private static ReviewItem toItem(VerificationRepository.Request r) {
        return new ReviewItem(r.id(), r.userId(), Status.valueOf(r.status()), r.rejectionReason(), r.createdAt(),
                r.reviewedAt(), r.reviewedBy());
    }
}
