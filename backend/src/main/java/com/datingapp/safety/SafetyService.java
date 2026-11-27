package com.datingapp.safety;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import com.datingapp.common.ratelimit.RateLimiter;
import com.datingapp.matching.MatchingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Blocking and reporting. A block takes effect everywhere at once (discovery, profiles, photos, chat,
 * likes), ends any match between the two, and is never revealed to the blocked person.
 */
@Service
public class SafetyService {

    public enum ReportReason { FAKE_PROFILE, HARASSMENT, INAPPROPRIATE_CONTENT, SPAM_OR_SCAM, UNDERAGE, HATE_SPEECH, OTHER }

    private static final int REPORTS_PER_HOUR = 10;

    private final SafetyRepository repository;
    private final MatchingService matching;
    private final RateLimiter rateLimiter;
    private final JsonMapper json;
    private final Clock clock;

    SafetyService(SafetyRepository repository, MatchingService matching, RateLimiter rateLimiter, JsonMapper json,
                  Clock clock) {
        this.repository = repository;
        this.matching = matching;
        this.rateLimiter = rateLimiter;
        this.json = json;
        this.clock = clock;
    }

    public record BlockedUserView(UUID userId, String displayName, Instant blockedAt) {
    }

    public record ReportCreated(UUID reportId) {
    }

    @Transactional
    public void block(UUID blocker, UUID blocked) {
        if (blocker.equals(blocked)) {
            throw new ValidationException(new ApiError.FieldViolation("userId", "You can't block yourself."));
        }
        if (!repository.userExists(blocked)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        repository.block(blocker, blocked, clock.instant());
        matching.endMatchBetween(blocker, blocked);
    }

    @Transactional
    public void unblock(UUID blocker, UUID blocked) {
        if (!repository.unblock(blocker, blocked)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
    }

    @Transactional(readOnly = true)
    public List<BlockedUserView> blockedUsers(UUID blocker) {
        return repository.blockedBy(blocker).stream()
                .map(b -> new BlockedUserView(b.userId(), b.displayName(), b.blockedAt())).toList();
    }

    /**
     * Files a report for moderators. The reported profile (and message, if any) is copied into the report,
     * so the evidence survives later edits. Optionally blocks the person in the same step.
     */
    @Transactional
    public ReportCreated report(UUID reporter, UUID reported, UUID messageId, ReportReason reason, String details,
                                boolean alsoBlock) {
        if (reporter.equals(reported)) {
            throw new ValidationException(new ApiError.FieldViolation("userId", "You can't report yourself."));
        }
        if (!repository.userExists(reported)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        rateLimiter.consume("report", reporter.toString(), REPORTS_PER_HOUR, Duration.ofHours(1));

        Map<String, Object> evidence = new LinkedHashMap<>();
        repository.profileSnapshotJson(reported).ifPresent(p -> evidence.put("profile", json.readTree(p)));
        if (messageId != null) {
            SafetyRepository.ReportedMessage message = repository.messageVisibleTo(messageId, reporter)
                    .filter(m -> m.senderId().equals(reported))
                    .orElseThrow(() -> new ValidationException(new ApiError.FieldViolation("messageId",
                            "That message can't be reported.")));
            evidence.put("message", Map.of("type", message.type(), "body", message.body() == null ? "" : message.body(),
                    "sentAt", message.createdAt().toString()));
        }
        String cleanDetails = details == null || details.isBlank() ? null : details.strip();
        UUID id = repository.insertReport(reporter, reported, messageId, reason.name(), cleanDetails,
                json.writeValueAsString(evidence), clock.instant());
        if (alsoBlock) {
            block(reporter, reported);
        }
        return new ReportCreated(id);
    }

    // ------------------------------------------------------------------ moderation (admin module)

    public enum ReportStatus { OPEN, IN_REVIEW, RESOLVED, DISMISSED }

    public enum ModerationAction { WARN, SUSPEND, BAN, REINSTATE, DISMISS_REPORT, REMOVE_PHOTO, REMOVE_CONTENT }

    public record ReportView(UUID id, UUID reporterId, UUID reportedUserId, String reportedName, UUID messageId,
                             ReportReason reason, String details, String evidenceJson, ReportStatus status,
                             UUID assignedAdminId, String assignedAdminEmail, Instant createdAt, Instant resolvedAt) {
    }

    public record ReportPage(List<ReportView> items, int total) {
    }

    public record ModerationEntry(UUID id, UUID reportId, String action, String note, String adminEmail,
                                  Instant createdAt) {
    }

    @Transactional(readOnly = true)
    public ReportPage reports(ReportStatus status, int page, int size) {
        return new ReportPage(repository.reports(status == null ? null : status.name(), size, page * size)
                .stream().map(SafetyService::toView).toList(),
                repository.countReports(status == null ? null : status.name()));
    }

    @Transactional(readOnly = true)
    public ReportView report(UUID reportId) {
        return repository.report(reportId).map(SafetyService::toView)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public int countReports(ReportStatus status) {
        return repository.countReports(status.name());
    }

    /** Takes a report: assigns it to the admin and marks it IN_REVIEW. */
    @Transactional
    public ReportView assign(UUID reportId, UUID adminId) {
        if (!repository.assign(reportId, adminId, clock.instant())) {
            throw new ApiException(ErrorCode.CONFLICT, "This report is already closed.");
        }
        return report(reportId);
    }

    /** Closes a report as RESOLVED or DISMISSED, with an optional note, and records it in the moderation history. */
    @Transactional
    public ReportView close(UUID reportId, UUID adminId, ReportStatus outcome, String note) {
        if (outcome != ReportStatus.RESOLVED && outcome != ReportStatus.DISMISSED) {
            throw new ValidationException(new ApiError.FieldViolation("outcome", "Choose RESOLVED or DISMISSED."));
        }
        ReportView report = report(reportId);
        if (!repository.close(reportId, adminId, outcome.name(), clock.instant())) {
            throw new ApiException(ErrorCode.CONFLICT, "This report is already closed.");
        }
        if (outcome == ReportStatus.DISMISSED) {
            recordModerationAction(reportId, report.reportedUserId(), adminId, ModerationAction.DISMISS_REPORT, note);
        }
        return report(reportId);
    }

    @Transactional
    public void recordModerationAction(UUID reportId, UUID targetUserId, UUID adminId, ModerationAction action,
                                       String note) {
        repository.insertModerationAction(reportId, targetUserId, adminId, action.name(),
                note == null || note.isBlank() ? null : note.strip(), clock.instant());
    }

    @Transactional(readOnly = true)
    public List<ModerationEntry> moderationHistory(UUID userId) {
        return repository.moderationHistory(userId);
    }

    @Transactional(readOnly = true)
    public int reportsAgainst(UUID userId) {
        return repository.countReportsAgainst(userId);
    }

    private static ReportView toView(SafetyRepository.ReportRow r) {
        return new ReportView(r.id(), r.reporterId(), r.reportedUserId(), r.reportedName(), r.messageId(),
                ReportReason.valueOf(r.reason()), r.details(), r.evidenceJson(), ReportStatus.valueOf(r.status()),
                r.assignedAdminId(), r.assignedAdminEmail(), r.createdAt(), r.resolvedAt());
    }
}
