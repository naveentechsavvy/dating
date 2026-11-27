package com.datingapp.premium;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Premium plans, subscriptions and entitlements.
 *
 * <p>No success is ever simulated: a subscription becomes ACTIVE only when Razorpay sends a webhook with a
 * valid signature saying the order was paid, for the exact amount and currency of the plan.
 */
@Service
public class PremiumService {

    private static final Logger log = LoggerFactory.getLogger(PremiumService.class);

    public enum Entitlement {
        UNLIMITED_LIKES("unlimitedLikes"), SEE_WHO_LIKES_YOU("seeWhoLikesYou"), UNDO("undo"), BOOST("boost");

        private final String key;

        Entitlement(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    /** Published when a payment activates a subscription. */
    public record SubscriptionActivated(UUID userId, String planName, Instant endsAt) {
    }

    public record Plan(UUID id, String code, String name, String description, long priceMinor, String currency,
                       int durationDays, Map<String, Boolean> entitlements, boolean active, int sortOrder) {
    }

    public record MyPremium(boolean active, String planName, Instant endsAt, Map<String, Boolean> entitlements,
                            boolean paymentsAvailable, int freeDailyLikes) {
    }

    /** What the app needs to open Razorpay Checkout. */
    public record Checkout(UUID subscriptionId, String orderId, long amountMinor, String currency, String keyId,
                           String planName) {
    }

    private final PremiumRepository repository;
    private final RazorpayGateway razorpay;
    private final ApplicationEventPublisher events;
    private final JsonMapper json;
    private final Clock clock;
    private final int freeDailyLikes;
    private final boolean likesListRequiresPremium;

    PremiumService(PremiumRepository repository, RazorpayGateway razorpay, ApplicationEventPublisher events,
                   JsonMapper json, Clock clock,
                   @Value("${app.premium.free-daily-likes:50}") int freeDailyLikes,
                   @Value("${app.premium.likes-list-requires-premium:true}") boolean likesListRequiresPremium) {
        this.repository = repository;
        this.razorpay = razorpay;
        this.events = events;
        this.json = json;
        this.clock = clock;
        this.freeDailyLikes = freeDailyLikes;
        this.likesListRequiresPremium = likesListRequiresPremium;
    }

    @Transactional(readOnly = true)
    public List<Plan> plans() {
        return repository.plans(true).stream().map(this::toPlan).toList();
    }

    @Transactional(readOnly = true)
    public MyPremium mine(UUID userId) {
        Instant now = clock.instant();
        return repository.activePlan(userId, now)
                .map(p -> new MyPremium(true, p.name(), repository.activeEndsAt(userId, now).orElse(null),
                        entitlements(p.entitlementsJson()), razorpay.configured(), freeDailyLikes))
                .orElse(new MyPremium(false, null, null, Map.of(), razorpay.configured(), freeDailyLikes));
    }

    @Transactional(readOnly = true)
    public boolean has(UUID userId, Entitlement entitlement) {
        return repository.activePlan(userId, clock.instant())
                .map(p -> Boolean.TRUE.equals(entitlements(p.entitlementsJson()).get(entitlement.key())))
                .orElse(false);
    }

    /** Whether the user has any active plan. */
    @Transactional(readOnly = true)
    public boolean isActive(UUID userId) {
        return repository.activePlan(userId, clock.instant()).isPresent();
    }

    public int freeDailyLikes() {
        return freeDailyLikes;
    }

    /** Whether free users only see how many people liked them, not who. */
    public boolean likesListRequiresPremium() {
        return likesListRequiresPremium;
    }

    /** Creates a Razorpay order for the plan. The subscription stays PENDING_PAYMENT until the webhook arrives. */
    @Transactional
    public Checkout checkout(UUID userId, UUID planId) {
        if (!razorpay.configured()) {
            throw new ApiException(ErrorCode.PAYMENTS_UNAVAILABLE);
        }
        Instant now = clock.instant();
        repository.expireEnded(userId, now);
        if (repository.activePlan(userId, now).isPresent()) {
            throw new ApiException(ErrorCode.ALREADY_PREMIUM);
        }
        PremiumRepository.PlanRow plan = repository.plan(planId).filter(PremiumRepository.PlanRow::active)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        UUID subscriptionId = UUID.randomUUID();
        String orderId;
        try {
            orderId = razorpay.createOrder(plan.priceMinor(), plan.currency(), subscriptionId.toString(),
                    Map.of("userId", userId.toString(), "planId", planId.toString()));
        } catch (RestClientException e) {
            log.error("Razorpay order creation failed", e);
            throw new ApiException(ErrorCode.PAYMENTS_UNAVAILABLE);
        }
        repository.insertPending(subscriptionId, userId, planId, RazorpayGateway.PROVIDER, orderId, now);
        return new Checkout(subscriptionId, orderId, plan.priceMinor(), plan.currency(), razorpay.keyId(), plan.name());
    }

    /**
     * Applies a Razorpay webhook. Invalid signatures are rejected. Duplicate deliveries are harmless: the
     * transaction id is unique and the subscription row is locked while it is updated.
     */
    @Transactional
    public void handleRazorpayWebhook(String rawBody, String signature) {
        if (!razorpay.signatureValid(rawBody, signature)) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Invalid webhook signature.");
        }
        JsonNode root = razorpay.parse(rawBody);
        String event = text(root.path("event"));
        JsonNode payment = root.path("payload").path("payment").path("entity");
        String orderId = text(payment.path("order_id"));
        if (orderId == null) {
            orderId = text(root.path("payload").path("order").path("entity").path("id"));
        }
        if (event == null || orderId == null) {
            return;
        }
        switch (event) {
            case "payment.captured", "order.paid" -> paid(orderId, text(payment.path("id")),
                    payment.path("amount").asLong(-1), text(payment.path("currency")));
            case "payment.failed" -> repository.lockByProviderRef(RazorpayGateway.PROVIDER, orderId)
                    .ifPresent(s -> repository.markFailed(s.id(), clock.instant()));
            default -> log.debug("Ignoring Razorpay event {}", event);
        }
    }

    private void paid(String orderId, String paymentId, long amount, String currency) {
        PremiumRepository.SubscriptionRow sub = repository.lockByProviderRef(RazorpayGateway.PROVIDER, orderId)
                .orElse(null);
        if (sub == null || paymentId == null) {
            log.warn("Razorpay payment for unknown order {}", orderId);
            return;
        }
        PremiumRepository.PlanRow plan = repository.plan(sub.planId()).orElseThrow();
        Instant now = clock.instant();
        if (amount != plan.priceMinor() || !plan.currency().equalsIgnoreCase(String.valueOf(currency))) {
            log.error("Razorpay payment {} amount {} {} does not match plan {}; not activating",
                    paymentId, amount, currency, plan.code());
            repository.recordTransaction(sub.id(), sub.userId(), RazorpayGateway.PROVIDER, paymentId, "FAILED",
                    Math.max(amount, 0), plan.currency(), now);
            return;
        }
        repository.recordTransaction(sub.id(), sub.userId(), RazorpayGateway.PROVIDER, paymentId, "SUCCEEDED",
                amount, plan.currency(), now);
        if (!"PENDING_PAYMENT".equals(sub.status())) {
            return; // already applied (Razorpay sends both payment.captured and order.paid)
        }
        repository.expireEnded(sub.userId(), now);
        if (repository.activePlan(sub.userId(), now).isPresent()) {
            // Paid twice (e.g. two checkouts in parallel). The money was received, so this must not be lost:
            // it is recorded above and left for support to refund, instead of breaking the one-active rule.
            log.error("User {} paid for a second subscription {} while one is active; needs a refund",
                    sub.userId(), sub.id());
            return;
        }
        Instant endsAt = now.plus(Duration.ofDays(plan.durationDays()));
        repository.activate(sub.id(), now, endsAt);
        events.publishEvent(new SubscriptionActivated(sub.userId(), plan.name(), endsAt));
    }

    // --- admin (Phase 7) ---

    @Transactional(readOnly = true)
    public List<Plan> allPlans() {
        return repository.plans(false).stream().map(this::toPlan).toList();
    }

    @Transactional
    public Plan savePlan(UUID id, String code, String name, String description, long priceMinor, String currency,
                         int durationDays, Map<String, Boolean> entitlements, boolean active, int sortOrder) {
        String ent = json.writeValueAsString(entitlements);
        UUID planId = id;
        if (id == null) {
            planId = repository.insertPlan(code, name, description, priceMinor, currency, durationDays, ent, active,
                    sortOrder);
        } else if (!repository.updatePlan(id, code, name, description, priceMinor, currency, durationDays, ent,
                active, sortOrder)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return toPlan(repository.plan(planId).orElseThrow());
    }

    @Transactional(readOnly = true)
    public int activeSubscriptions() {
        return repository.countActiveSubscriptions(clock.instant());
    }

    private Plan toPlan(PremiumRepository.PlanRow p) {
        return new Plan(p.id(), p.code(), p.name(), p.description(), p.priceMinor(), p.currency(), p.durationDays(),
                entitlements(p.entitlementsJson()), p.active(), p.sortOrder());
    }

    private Map<String, Boolean> entitlements(String jsonText) {
        return json.readValue(jsonText, new TypeReference<Map<String, Boolean>>() { });
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asString();
        return value == null || value.isEmpty() ? null : value;
    }
}
