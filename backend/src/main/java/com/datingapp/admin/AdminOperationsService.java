package com.datingapp.admin;

import com.datingapp.auth.SessionService;
import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import com.datingapp.media.PhotoService;
import com.datingapp.notification.NotificationService;
import com.datingapp.premium.PremiumService;
import com.datingapp.safety.SafetyService;
import com.datingapp.safety.SafetyService.ModerationAction;
import com.datingapp.user.UserService;
import com.datingapp.user.UserStatus;
import com.datingapp.verification.VerificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything moderators and support staff do: the dashboard, user search and account actions, photo
 * moderation, selfie verification and reports. Each change is written to the audit log in the same
 * transaction. Which role may call what is enforced in the controllers.
 */
@Service
public class AdminOperationsService {

    public enum UserAction { WARN, SUSPEND, BAN, REINSTATE }

    private final AdminDirectoryRepository directory;
    private final UserService users;
    private final SessionService sessions;
    private final PhotoService photos;
    private final VerificationService verification;
    private final SafetyService safety;
    private final NotificationService notifications;
    private final PremiumService premium;
    private final AuditService audit;
    private final Clock clock;

    AdminOperationsService(AdminDirectoryRepository directory, UserService users, SessionService sessions,
                           PhotoService photos, VerificationService verification, SafetyService safety,
                           NotificationService notifications, PremiumService premium, AuditService audit, Clock clock) {
        this.directory = directory;
        this.users = users;
        this.sessions = sessions;
        this.photos = photos;
        this.verification = verification;
        this.safety = safety;
        this.notifications = notifications;
        this.premium = premium;
        this.audit = audit;
        this.clock = clock;
    }

    public record Dashboard(AdminDirectoryRepository.Stats stats, int activeSubscriptions,
                            List<AdminDirectoryRepository.DayCount> signupsLast14Days, int flaggedAccounts) {
    }

    // Rules for automatic flags. A flag only puts an account on the moderators' list; it never acts on its own.
    static final int FLAG_LIKES_PER_HOUR = 100;
    static final int FLAG_REPORTERS_30_DAYS = 3;
    static final int FLAG_HURTFUL_MESSAGES_7_DAYS = 3;
    static final int FLAG_SAME_MESSAGE_MATCHES_24H = 5;

    /** An account that matched one or more rules, with a plain-language reason for each. */
    public record FlaggedAccount(UUID id, String email, String phone, String displayName, String status,
                                 List<String> reasons) {
    }

    public record UserSummary(UUID id, String email, String phone, String displayName, String status, boolean verified,
                              Instant createdAt, Instant lastLoginAt, int reportCount) {
    }

    public record UserPage(List<UserSummary> items, int total) {
    }

    public record UserDetail(UserSummary account, AdminDirectoryRepository.ProfileRow profile,
                             List<PhotoService.PhotoView> photos, VerificationService.VerificationStatus verification,
                             List<SafetyService.ModerationEntry> moderationHistory) {
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard() {
        Instant now = clock.instant();
        return new Dashboard(directory.stats(now), premium.activeSubscriptions(), directory.signupsPerDay(now, 14),
                flagged().size());
    }

    /**
     * Accounts that look suspicious: liking very fast (bots), reported by several people, sending messages
     * the sender was warned may be hurtful, or pasting the same long message into many chats (spam, scams).
     */
    @Transactional(readOnly = true)
    public List<FlaggedAccount> flagged() {
        return directory.flagCounts(clock.instant(), FLAG_LIKES_PER_HOUR, FLAG_REPORTERS_30_DAYS,
                FLAG_HURTFUL_MESSAGES_7_DAYS, FLAG_SAME_MESSAGE_MATCHES_24H).stream().map(c -> {
            List<String> reasons = new java.util.ArrayList<>();
            if (c.likesLastHour() >= FLAG_LIKES_PER_HOUR) {
                reasons.add("Liked " + c.likesLastHour() + " people in the last hour");
            }
            if (c.reportersLast30Days() >= FLAG_REPORTERS_30_DAYS) {
                reasons.add("Reported by " + c.reportersLast30Days() + " people in 30 days");
            }
            if (c.hurtfulMessagesLast7Days() >= FLAG_HURTFUL_MESSAGES_7_DAYS) {
                reasons.add("Sent " + c.hurtfulMessagesLast7Days()
                        + " messages after a \"may be hurtful\" warning in 7 days");
            }
            if (c.sameMessageMatches24h() >= FLAG_SAME_MESSAGE_MATCHES_24H) {
                reasons.add("Sent the same message to " + c.sameMessageMatches24h() + " matches in 24 hours");
            }
            return new FlaggedAccount(c.id(), c.email(), c.phone(), c.displayName(), c.status(), reasons);
        }).toList();
    }

    @Transactional(readOnly = true)
    public UserPage users(String query, UserStatus status, int page, int size) {
        String s = status == null ? null : status.name();
        return new UserPage(directory.searchUsers(query, s, size, page * size).stream().map(this::summary).toList(),
                directory.countUsers(query, s));
    }

    @Transactional(readOnly = true)
    public UserDetail user(UUID userId) {
        UserSummary account = directory.user(userId).map(this::summary)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return new UserDetail(account, directory.profile(userId).orElse(null), photos.listForModeration(userId),
                verification.status(userId), safety.moderationHistory(userId));
    }

    /**
     * Warns, suspends, bans or reinstates a user. Suspending or banning signs them out everywhere at once; the
     * user is told by an in-app notification. {@code reportId} links the action to the report that caused it.
     */
    @Transactional
    public UserDetail act(UUID adminId, UUID userId, UserAction action, String note, UUID reportId, String ip) {
        if ((action == UserAction.WARN || action == UserAction.SUSPEND || action == UserAction.BAN)
                && (note == null || note.isBlank())) {
            throw new ValidationException(new ApiError.FieldViolation("note", "Explain the reason; the user sees it."));
        }
        switch (action) {
            case SUSPEND -> users.setStatusByModerator(userId, UserStatus.SUSPENDED);
            case BAN -> users.setStatusByModerator(userId, UserStatus.BANNED);
            case REINSTATE -> users.setStatusByModerator(userId, UserStatus.ACTIVE);
            case WARN -> users.getAccount(userId);
        }
        if (action == UserAction.SUSPEND || action == UserAction.BAN) {
            sessions.endAllSessions(userId);
        }
        safety.recordModerationAction(reportId, userId, adminId, ModerationAction.valueOf(action.name()), note);
        String title = switch (action) {
            case WARN -> "A warning about your account";
            case SUSPEND -> "Your account is suspended";
            case BAN -> "Your account is banned";
            case REINSTATE -> "Your account is active again";
        };
        notifications.notify(userId, NotificationService.Type.ACCOUNT_UPDATE, title,
                note == null || note.isBlank() ? "Thanks for your patience." : note.strip(), Map.of());
        Map<String, Object> meta = new HashMap<>();
        meta.put("note", note);
        if (reportId != null) {
            meta.put("reportId", reportId.toString());
        }
        audit.record(adminId, "USER_" + action.name(), "USER", userId, meta, ip);
        return user(userId);
    }

    @Transactional
    public void moderatePhoto(UUID adminId, UUID photoId, PhotoService.ModerationStatus status, String ip) {
        UUID owner = photos.moderate(photoId, status);
        if (status == PhotoService.ModerationStatus.REJECTED) {
            safety.recordModerationAction(null, owner, adminId, ModerationAction.REMOVE_PHOTO, null);
        }
        audit.record(adminId, "PHOTO_" + status.name(), "PHOTO", photoId, Map.of("userId", owner.toString()), ip);
    }

    @Transactional
    public VerificationService.ReviewItem decideVerification(UUID adminId, UUID requestId, boolean approve,
                                                             String reason, String ip) {
        if (!approve && (reason == null || reason.isBlank())) {
            throw new ValidationException(new ApiError.FieldViolation("reason", "Tell the user why, so they can retry."));
        }
        VerificationService.ReviewItem item = verification.decide(adminId, requestId, approve,
                approve ? null : reason.strip());
        audit.record(adminId, approve ? "VERIFICATION_APPROVED" : "VERIFICATION_REJECTED", "VERIFICATION", requestId,
                Map.of("userId", item.userId().toString()), ip);
        return item;
    }

    @Transactional
    public SafetyService.ReportView assignReport(UUID adminId, UUID reportId, String ip) {
        SafetyService.ReportView report = safety.assign(reportId, adminId);
        audit.record(adminId, "REPORT_ASSIGNED", "REPORT", reportId, Map.of(), ip);
        return report;
    }

    @Transactional
    public SafetyService.ReportView closeReport(UUID adminId, UUID reportId, SafetyService.ReportStatus outcome,
                                                String note, String ip) {
        SafetyService.ReportView report = safety.close(reportId, adminId, outcome, note);
        Map<String, Object> meta = new HashMap<>();
        meta.put("outcome", outcome.name());
        meta.put("note", note);
        audit.record(adminId, "REPORT_CLOSED", "REPORT", reportId, meta, ip);
        return report;
    }

    private UserSummary summary(AdminDirectoryRepository.UserRow r) {
        return new UserSummary(r.id(), r.email(), r.phone(), r.displayName(), r.status(), r.verified(), r.createdAt(),
                r.lastLoginAt(), r.reportCount());
    }
}
