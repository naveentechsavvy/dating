package com.datingapp.user;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * "Hide me from my contacts": people whose phone numbers are in your contacts don't see you in Discover,
 * and you don't see them.
 *
 * <p>Privacy: numbers are never stored. The app sends them once over HTTPS; the server keeps only a keyed
 * hash (HMAC-SHA256 with {@code app.contacts.hash-secret}), which can't be reversed without the secret, the
 * way a plain hash of a 10-digit number could. Matching works because each account's own <em>verified</em>
 * phone number is hashed the same way. Turning the feature off deletes the hashes.
 */
@Service
public class HiddenContactsService {

    static final int MAX_CONTACTS = 5000;
    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{6,14}$");
    private static final Logger log = LoggerFactory.getLogger(HiddenContactsService.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final byte[] secret;
    private final String defaultCountryCode;

    HiddenContactsService(NamedParameterJdbcTemplate jdbc,
                          @Value("${app.contacts.hash-secret:}") String secret,
                          @Value("${app.contacts.default-country-code:91}") String defaultCountryCode) {
        this.jdbc = jdbc;
        String s = secret == null ? "" : secret.strip();
        if (!s.isEmpty() && s.length() < 32) {
            throw new IllegalStateException("app.contacts.hash-secret (CONTACTS_HASH_SECRET) must be at least 32 characters");
        }
        this.secret = s.isEmpty() ? null : s.getBytes(StandardCharsets.UTF_8);
        if (!defaultCountryCode.matches("[1-9][0-9]{0,2}")) {
            throw new IllegalStateException("app.contacts.default-country-code must be a calling code such as 91");
        }
        this.defaultCountryCode = defaultCountryCode;
    }

    public record Status(boolean available, boolean enabled, int count) {
    }

    public boolean available() {
        return secret != null;
    }

    @Transactional(readOnly = true)
    public Status status(UUID userId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM hidden_contacts WHERE user_id = :u",
                new MapSqlParameterSource("u", userId), Integer.class);
        int count = n == null ? 0 : n;
        return new Status(available(), count > 0, count);
    }

    /**
     * Replaces the hidden contacts with these numbers. Numbers that can't be read as phone numbers are
     * skipped. Numbers without a country code get {@code app.contacts.default-country-code}.
     */
    @Transactional
    public Status replace(UUID userId, Collection<String> phoneNumbers) {
        if (!available()) {
            throw new ApiException(ErrorCode.CONTACTS_UNAVAILABLE);
        }
        if (phoneNumbers.size() > MAX_CONTACTS) {
            throw new ValidationException(new ApiError.FieldViolation("phoneNumbers",
                    "Send up to " + MAX_CONTACTS + " phone numbers."));
        }
        Set<String> hashes = new LinkedHashSet<>();
        for (String raw : phoneNumbers) {
            normalize(raw).ifPresent(e164 -> hashes.add(java.util.HexFormat.of().formatHex(hash(e164))));
        }
        MapSqlParameterSource user = new MapSqlParameterSource("u", userId);
        jdbc.update("DELETE FROM hidden_contacts WHERE user_id = :u", user);
        MapSqlParameterSource[] rows = hashes.stream()
                .map(h -> new MapSqlParameterSource("u", userId).addValue("h", java.util.HexFormat.of().parseHex(h)))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("INSERT INTO hidden_contacts (user_id, phone_hash) VALUES (:u, :h) ON CONFLICT DO NOTHING",
                rows);
        return status(userId);
    }

    @Transactional
    public Status clear(UUID userId) {
        jdbc.update("DELETE FROM hidden_contacts WHERE user_id = :u", new MapSqlParameterSource("u", userId));
        return status(userId);
    }

    /** Stores the keyed hash of the account's own verified phone number, so contacts can match it. */
    @Transactional
    public void recordVerifiedPhone(UUID userId, String phoneE164) {
        if (available() && phoneE164 != null) {
            jdbc.update("UPDATE users SET phone_hash = :h WHERE id = :u AND phone_e164 = :p",
                    new MapSqlParameterSource("u", userId).addValue("p", phoneE164).addValue("h", hash(phoneE164)));
        }
    }

    /** Fills in hashes for verified phone numbers (accounts created before the secret was set). */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void backfill() {
        if (!available()) {
            return;
        }
        List<Object[]> pending = jdbc.query("""
                SELECT id, phone_e164 FROM users
                 WHERE phone_e164 IS NOT NULL AND phone_verified_at IS NOT NULL AND phone_hash IS NULL""",
                new MapSqlParameterSource(), (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2)});
        for (Object[] row : pending) {
            recordVerifiedPhone((UUID) row[0], (String) row[1]);
        }
        if (!pending.isEmpty()) {
            log.info("Stored contact-matching hashes for {} phone numbers", pending.size());
        }
    }

    /** Reads a phone number as typed in an address book: spaces, dashes, brackets, 00 or a leading 0 are fine. */
    Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.strip();
        boolean international = trimmed.startsWith("+");
        String digits = trimmed.replaceAll("[^0-9]", "");
        String e164;
        if (international) {
            e164 = "+" + digits;
        } else if (digits.startsWith("00")) {
            e164 = "+" + digits.substring(2);
        } else if (digits.startsWith("0") && digits.length() == 11) {
            e164 = "+" + defaultCountryCode + digits.substring(1);
        } else if (digits.length() == 10) {
            e164 = "+" + defaultCountryCode + digits;
        } else {
            e164 = "+" + digits;
        }
        return E164.matcher(e164).matches() ? Optional.of(e164) : Optional.empty();
    }

    private byte[] hash(String e164) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(("contact:" + e164).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }
}
