package com.datingapp.admin;

import com.datingapp.admin.AdminAccountService.AdminView;
import com.datingapp.admin.AdminAccountService.LoginResult;
import com.datingapp.admin.AdminAccountService.Role;
import com.datingapp.admin.AdminOperationsService.Dashboard;
import com.datingapp.admin.AdminOperationsService.UserAction;
import com.datingapp.admin.AdminOperationsService.UserDetail;
import com.datingapp.admin.AdminOperationsService.UserPage;
import com.datingapp.chat.ChatService;
import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentAdminId;
import com.datingapp.common.web.ClientInfo;
import com.datingapp.dates.DateIdeasService;
import com.datingapp.media.PhotoService;
import com.datingapp.premium.PremiumService;
import com.datingapp.profile.ProfileService;
import com.datingapp.safety.SafetyService;
import com.datingapp.user.UserStatus;
import com.datingapp.verification.VerificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Admin panel API. Every endpoint needs an admin token (except login); role rules:
 * SUPPORT reads, MODERATOR also moderates and edits content, SUPER_ADMIN also bans and manages admins, plans
 * and the audit log.
 */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin")
public class AdminController {

    private static final String MODERATOR = "hasAnyRole('SUPER_ADMIN', 'MODERATOR')";
    private static final String SUPER_ADMIN = "hasRole('SUPER_ADMIN')";
    private static final int MAX_PAGE = 100;

    private final AdminAccountService accounts;
    private final AdminOperationsService operations;
    private final AuditService audit;
    private final VerificationService verification;
    private final SafetyService safety;
    private final PhotoService photos;
    private final ChatService chat;
    private final ProfileService profiles;
    private final DateIdeasService dateIdeas;
    private final PremiumService premium;

    public AdminController(AdminAccountService accounts, AdminOperationsService operations, AuditService audit,
                           VerificationService verification, SafetyService safety, PhotoService photos,
                           ChatService chat, ProfileService profiles, DateIdeasService dateIdeas,
                           PremiumService premium) {
        this.accounts = accounts;
        this.operations = operations;
        this.audit = audit;
        this.verification = verification;
        this.safety = safety;
        this.photos = photos;
        this.chat = chat;
        this.profiles = profiles;
        this.dateIdeas = dateIdeas;
        this.premium = premium;
    }

    // ------------------------------------------------------------------ requests

    public record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {
    }

    public record UserActionRequest(@NotNull UserAction action, @Size(max = 1000) String note, UUID reportId) {
    }

    public record PhotoModerationRequest(@NotNull PhotoService.ModerationStatus status) {
    }

    public record VerificationDecision(boolean approve, @Size(max = 500) String reason) {
    }

    public record CloseReportRequest(@NotNull SafetyService.ReportStatus outcome, @Size(max = 1000) String note) {
    }

    public record IcebreakerRequest(@NotBlank @Size(max = 300) String text, @Size(max = 50) String category,
                                    boolean active) {
    }

    public record InterestRequest(@NotBlank @Size(max = 50) String name, @NotBlank @Size(max = 50) String category,
                                  boolean active) {
    }

    public record DateIdeaRequest(@NotBlank @Size(max = 150) String title, @Size(max = 1000) String description,
                                  @NotNull DateIdeasService.Category category, @Size(max = 100) String city,
                                  @Size(max = 150) String venueName, @Min(1) @Max(4) Integer priceLevel,
                                  @DecimalMin("-90") @DecimalMax("90") Double latitude,
                                  @DecimalMin("-180") @DecimalMax("180") Double longitude, boolean active) {
    }

    public record PlanRequest(@NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,50}$") String code,
                              @NotBlank @Size(max = 100) String name, @Size(max = 500) String description,
                              @NotNull @Min(0) Long priceMinor, @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
                              @NotNull @Min(1) @Max(3650) Integer durationDays,
                              @NotNull Map<String, Boolean> entitlements, boolean active, int sortOrder) {
    }

    public record CreateAdminRequest(@NotBlank @Email @Size(max = 254) String email,
                                     @NotBlank @Size(max = 100) String displayName, @NotNull Role role,
                                     @NotBlank @Size(max = 128) String password) {
    }

    public record UpdateAdminRequest(@NotNull Role role, boolean active) {
    }

    // ------------------------------------------------------------------ auth

    @PostMapping("/auth/login")
    @Operation(summary = "Admin sign-in (token valid for 2 hours)")
    public ApiResponse<LoginResult> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return ApiResponse.ok(accounts.login(body.email(), body.password(), ClientInfo.from(request).ip()));
    }

    @GetMapping("/me")
    @Operation(summary = "The signed-in admin")
    public ApiResponse<AdminView> me(@CurrentAdminId UUID adminId) {
        return ApiResponse.ok(accounts.requireActive(adminId));
    }

    // ------------------------------------------------------------------ dashboard and users

    @GetMapping("/dashboard")
    public ApiResponse<Dashboard> dashboard() {
        return ApiResponse.ok(operations.dashboard());
    }

    @GetMapping("/users")
    @Operation(summary = "Search users by email, phone, name or id")
    public ApiResponse<UserPage> users(@RequestParam(required = false) String q,
                                       @RequestParam(required = false) UserStatus status,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "25") int size) {
        return ApiResponse.ok(operations.users(q, status, Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE)));
    }

    @GetMapping("/flagged")
    @Operation(summary = "Accounts flagged by the automatic rules (fast liking, many reports, hurtful or repeated messages)")
    public ApiResponse<List<AdminOperationsService.FlaggedAccount>> flagged() {
        return ApiResponse.ok(operations.flagged());
    }

    @GetMapping("/users/{userId}")
    public ApiResponse<UserDetail> user(@PathVariable UUID userId) {
        return ApiResponse.ok(operations.user(userId));
    }

    @PostMapping("/users/{userId}/actions")
    @PreAuthorize(MODERATOR)
    @Operation(summary = "Warn, suspend, ban (super admin only) or reinstate a user")
    public ApiResponse<UserDetail> act(@CurrentAdminId UUID adminId, @PathVariable UUID userId,
                                       @Valid @RequestBody UserActionRequest body, HttpServletRequest request) {
        if (body.action() == UserAction.BAN) {
            requireSuperAdmin(adminId);
        }
        return ApiResponse.ok(operations.act(adminId, userId, body.action(), body.note(), body.reportId(), ip(request)));
    }

    @GetMapping("/photos/{photoId}")
    @Operation(summary = "Photo bytes for review")
    public ResponseEntity<byte[]> photo(@PathVariable UUID photoId) {
        PhotoService.PhotoContent content = photos.contentForModeration(photoId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(content.contentType()))
                .cacheControl(CacheControl.noStore()).body(content.bytes());
    }

    @PostMapping("/photos/{photoId}/moderation")
    @PreAuthorize(MODERATOR)
    public ApiResponse<Void> moderatePhoto(@CurrentAdminId UUID adminId, @PathVariable UUID photoId,
                                           @Valid @RequestBody PhotoModerationRequest body, HttpServletRequest request) {
        operations.moderatePhoto(adminId, photoId, body.status(), ip(request));
        return ApiResponse.ok(null);
    }

    // ------------------------------------------------------------------ verifications

    public record VerificationPage(List<VerificationService.ReviewItem> items, int total) {
    }

    @GetMapping("/verifications")
    public ApiResponse<VerificationPage> verifications(
            @RequestParam(defaultValue = "PENDING") VerificationService.Status status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        int s = Math.clamp(size, 1, MAX_PAGE);
        return ApiResponse.ok(new VerificationPage(verification.queue(status, s, Math.max(page, 0) * s),
                verification.count(status)));
    }

    @GetMapping("/verifications/{requestId}/selfie")
    public ResponseEntity<byte[]> selfie(@PathVariable UUID requestId) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
                .body(verification.selfie(requestId));
    }

    @PostMapping("/verifications/{requestId}/decision")
    @PreAuthorize(MODERATOR)
    public ApiResponse<VerificationService.ReviewItem> decide(@CurrentAdminId UUID adminId, @PathVariable UUID requestId,
                                                              @Valid @RequestBody VerificationDecision body,
                                                              HttpServletRequest request) {
        return ApiResponse.ok(operations.decideVerification(adminId, requestId, body.approve(), body.reason(), ip(request)));
    }

    // ------------------------------------------------------------------ reports

    @GetMapping("/reports")
    public ApiResponse<SafetyService.ReportPage> reports(@RequestParam(required = false) SafetyService.ReportStatus status,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "25") int size) {
        return ApiResponse.ok(safety.reports(status, Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE)));
    }

    @GetMapping("/reports/{reportId}")
    public ApiResponse<SafetyService.ReportView> report(@PathVariable UUID reportId) {
        return ApiResponse.ok(safety.report(reportId));
    }

    @PostMapping("/reports/{reportId}/assign")
    @PreAuthorize(MODERATOR)
    public ApiResponse<SafetyService.ReportView> assign(@CurrentAdminId UUID adminId, @PathVariable UUID reportId,
                                                        HttpServletRequest request) {
        return ApiResponse.ok(operations.assignReport(adminId, reportId, ip(request)));
    }

    @PostMapping("/reports/{reportId}/close")
    @PreAuthorize(MODERATOR)
    public ApiResponse<SafetyService.ReportView> close(@CurrentAdminId UUID adminId, @PathVariable UUID reportId,
                                                       @Valid @RequestBody CloseReportRequest body,
                                                       HttpServletRequest request) {
        return ApiResponse.ok(operations.closeReport(adminId, reportId, body.outcome(), body.note(), ip(request)));
    }

    // ------------------------------------------------------------------ content

    @GetMapping("/content/icebreakers")
    public ApiResponse<List<ChatService.IcebreakerAdmin>> icebreakers() {
        return ApiResponse.ok(chat.allIcebreakers());
    }

    @PostMapping("/content/icebreakers")
    @PreAuthorize(MODERATOR)
    public ApiResponse<ChatService.IcebreakerAdmin> createIcebreaker(@CurrentAdminId UUID adminId,
                                                                     @Valid @RequestBody IcebreakerRequest body,
                                                                     HttpServletRequest request) {
        ChatService.IcebreakerAdmin saved = chat.saveIcebreaker(null, body.text(), body.category(), body.active(), adminId);
        audit.record(adminId, "ICEBREAKER_CREATED", "ICEBREAKER", saved.id(), Map.of(), ip(request));
        return ApiResponse.ok(saved);
    }

    @PutMapping("/content/icebreakers/{id}")
    @PreAuthorize(MODERATOR)
    public ApiResponse<ChatService.IcebreakerAdmin> updateIcebreaker(@CurrentAdminId UUID adminId, @PathVariable UUID id,
                                                                     @Valid @RequestBody IcebreakerRequest body,
                                                                     HttpServletRequest request) {
        ChatService.IcebreakerAdmin saved = chat.saveIcebreaker(id, body.text(), body.category(), body.active(), adminId);
        audit.record(adminId, "ICEBREAKER_UPDATED", "ICEBREAKER", id, Map.of("active", body.active()), ip(request));
        return ApiResponse.ok(saved);
    }

    @GetMapping("/content/interests")
    public ApiResponse<List<ProfileService.InterestAdmin>> interests() {
        return ApiResponse.ok(profiles.allInterests());
    }

    @PostMapping("/content/interests")
    @PreAuthorize(MODERATOR)
    public ApiResponse<ProfileService.InterestAdmin> createInterest(@CurrentAdminId UUID adminId,
                                                                    @Valid @RequestBody InterestRequest body,
                                                                    HttpServletRequest request) {
        ProfileService.InterestAdmin saved = profiles.saveInterest(null, body.name(), body.category(), body.active());
        audit.record(adminId, "INTEREST_CREATED", "INTEREST", saved.id(), Map.of("name", saved.name()), ip(request));
        return ApiResponse.ok(saved);
    }

    @PutMapping("/content/interests/{id}")
    @PreAuthorize(MODERATOR)
    public ApiResponse<ProfileService.InterestAdmin> updateInterest(@CurrentAdminId UUID adminId, @PathVariable long id,
                                                                    @Valid @RequestBody InterestRequest body,
                                                                    HttpServletRequest request) {
        ProfileService.InterestAdmin saved = profiles.saveInterest(id, body.name(), body.category(), body.active());
        audit.record(adminId, "INTEREST_UPDATED", "INTEREST", id, Map.of("active", body.active()), ip(request));
        return ApiResponse.ok(saved);
    }

    public record PromptRequest(@NotBlank @Size(max = 150) String text, @Size(max = 50) String category,
                                boolean active) {
    }

    @GetMapping("/content/prompts")
    public ApiResponse<List<ProfileService.PromptAdmin>> prompts() {
        return ApiResponse.ok(profiles.allPrompts());
    }

    @PostMapping("/content/prompts")
    @PreAuthorize(MODERATOR)
    public ApiResponse<ProfileService.PromptAdmin> createPrompt(@CurrentAdminId UUID adminId,
                                                                @Valid @RequestBody PromptRequest body,
                                                                HttpServletRequest request) {
        ProfileService.PromptAdmin saved = profiles.savePrompt(null, body.text(), body.category(), body.active());
        audit.record(adminId, "PROMPT_CREATED", "PROMPT", saved.id(), Map.of("text", saved.text()), ip(request));
        return ApiResponse.ok(saved);
    }

    @PutMapping("/content/prompts/{id}")
    @PreAuthorize(MODERATOR)
    public ApiResponse<ProfileService.PromptAdmin> updatePrompt(@CurrentAdminId UUID adminId, @PathVariable long id,
                                                                @Valid @RequestBody PromptRequest body,
                                                                HttpServletRequest request) {
        ProfileService.PromptAdmin saved = profiles.savePrompt(id, body.text(), body.category(), body.active());
        audit.record(adminId, "PROMPT_UPDATED", "PROMPT", id, Map.of("active", body.active()), ip(request));
        return ApiResponse.ok(saved);
    }

    @GetMapping("/content/date-ideas")
    public ApiResponse<List<DateIdeasService.DateIdea>> dateIdeas() {
        return ApiResponse.ok(dateIdeas.all());
    }

    @PostMapping("/content/date-ideas")
    @PreAuthorize(MODERATOR)
    public ApiResponse<DateIdeasService.DateIdea> createDateIdea(@CurrentAdminId UUID adminId,
                                                                 @Valid @RequestBody DateIdeaRequest body,
                                                                 HttpServletRequest request) {
        return ApiResponse.ok(saveDateIdea(adminId, null, body, request));
    }

    @PutMapping("/content/date-ideas/{id}")
    @PreAuthorize(MODERATOR)
    public ApiResponse<DateIdeasService.DateIdea> updateDateIdea(@CurrentAdminId UUID adminId, @PathVariable UUID id,
                                                                 @Valid @RequestBody DateIdeaRequest body,
                                                                 HttpServletRequest request) {
        return ApiResponse.ok(saveDateIdea(adminId, id, body, request));
    }

    // ------------------------------------------------------------------ super admin: plans, admins, audit

    @GetMapping("/plans")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<List<PremiumService.Plan>> plans() {
        return ApiResponse.ok(premium.allPlans());
    }

    @PostMapping("/plans")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<PremiumService.Plan> createPlan(@CurrentAdminId UUID adminId, @Valid @RequestBody PlanRequest body,
                                                       HttpServletRequest request) {
        return ApiResponse.ok(savePlan(adminId, null, body, request));
    }

    @PutMapping("/plans/{id}")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<PremiumService.Plan> updatePlan(@CurrentAdminId UUID adminId, @PathVariable UUID id,
                                                       @Valid @RequestBody PlanRequest body, HttpServletRequest request) {
        return ApiResponse.ok(savePlan(adminId, id, body, request));
    }

    @GetMapping("/admins")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<List<AdminView>> admins() {
        return ApiResponse.ok(accounts.list());
    }

    @PostMapping("/admins")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<AdminView> createAdmin(@CurrentAdminId UUID adminId, @Valid @RequestBody CreateAdminRequest body,
                                              HttpServletRequest request) {
        return ApiResponse.ok(accounts.create(adminId, body.email(), body.displayName(), body.role(), body.password(),
                ip(request)));
    }

    @PutMapping("/admins/{id}")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<AdminView> updateAdmin(@CurrentAdminId UUID adminId, @PathVariable UUID id,
                                              @Valid @RequestBody UpdateAdminRequest body, HttpServletRequest request) {
        return ApiResponse.ok(accounts.update(adminId, id, body.role(), body.active(), ip(request)));
    }

    @GetMapping("/audit")
    @PreAuthorize(SUPER_ADMIN)
    public ApiResponse<AuditService.AuditPage> auditLog(@RequestParam(required = false) String action,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(audit.list(action, Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE)));
    }

    // ------------------------------------------------------------------ helpers

    private DateIdeasService.DateIdea saveDateIdea(UUID adminId, UUID id, DateIdeaRequest body,
                                                   HttpServletRequest request) {
        DateIdeasService.DateIdea saved = dateIdeas.save(id, adminId, body.title().strip(), blankToNull(body.description()),
                body.category(), blankToNull(body.city()), blankToNull(body.venueName()), body.priceLevel(),
                body.latitude(), body.longitude(), body.active());
        audit.record(adminId, id == null ? "DATE_IDEA_CREATED" : "DATE_IDEA_UPDATED", "DATE_IDEA", saved.id(),
                Map.of("title", saved.title()), ip(request));
        return saved;
    }

    private PremiumService.Plan savePlan(UUID adminId, UUID id, PlanRequest body, HttpServletRequest request) {
        PremiumService.Plan saved = premium.savePlan(id, body.code(), body.name(), blankToNull(body.description()),
                body.priceMinor(), body.currency(), body.durationDays(), body.entitlements(), body.active(),
                body.sortOrder());
        audit.record(adminId, id == null ? "PLAN_CREATED" : "PLAN_UPDATED", "PLAN", saved.id(),
                Map.of("code", saved.code(), "priceMinor", saved.priceMinor(), "active", saved.active()), ip(request));
        return saved;
    }

    private void requireSuperAdmin(UUID adminId) {
        if (accounts.requireActive(adminId).role() != Role.SUPER_ADMIN) {
            throw new org.springframework.security.access.AccessDeniedException("Only super admins can ban users.");
        }
    }

    private static String ip(HttpServletRequest request) {
        return ClientInfo.from(request).ip();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
