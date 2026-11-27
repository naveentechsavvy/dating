package com.datingapp.user;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Accounts and credentials. This is the only way other modules read or change {@code users} rows.
 */
@Service
public class UserService {

    private final UserRepository users;
    private final ConsentRepository consents;
    private final PasswordEncoder passwordEncoder;
    private final HiddenContactsService hiddenContacts;
    private final Clock clock;
    // Checked when an account does not exist, so a failed login takes the same time either way.
    private final String timingDummyHash;

    public UserService(UserRepository users, ConsentRepository consents, PasswordEncoder passwordEncoder,
                       HiddenContactsService hiddenContacts, Clock clock) {
        this.users = users;
        this.consents = consents;
        this.passwordEncoder = passwordEncoder;
        this.hiddenContacts = hiddenContacts;
        this.clock = clock;
        this.timingDummyHash = passwordEncoder.encode("timing-equaliser-not-a-real-password-1");
    }

    /**
     * Creates an account awaiting OTP verification and records acceptance of the Terms and Privacy Policy.
     * An existing <em>unverified</em> account for the same identifier is taken over (new password), because
     * nobody has proven ownership of it yet. A verified account is never touched.
     */
    @Transactional
    public UserAccount registerPending(ContactIdentifier identifier, String rawPassword, String policyVersion) {
        PasswordPolicy.validate(rawPassword, "password");
        String hash = passwordEncoder.encode(rawPassword);

        User user = find(identifier).map(existing -> {
            if (existing.getStatus() != UserStatus.PENDING_VERIFICATION) {
                throw new ApiException(ErrorCode.ACCOUNT_ALREADY_EXISTS);
            }
            existing.changePasswordHash(hash);
            return existing;
        }).orElseGet(() -> users.save(new User(identifier, hash)));

        Instant now = clock.instant();
        for (Consent.Type type : List.of(Consent.Type.TERMS, Consent.Type.PRIVACY_POLICY)) {
            if (!consents.existsByUserIdAndConsentTypeAndPolicyVersion(user.getId(), type, policyVersion)) {
                consents.save(new Consent(user.getId(), type, policyVersion, now));
            }
        }
        users.flush();
        return user.toAccount();
    }

    /**
     * Checks the password and the account's standing.
     *
     * @throws ApiException INVALID_CREDENTIALS (unknown account or wrong password), ACCOUNT_SUSPENDED or
     *                      ACCOUNT_BANNED. Standing is only revealed after a correct password.
     */
    @Transactional(readOnly = true)
    public UserAccount authenticate(ContactIdentifier identifier, String rawPassword) {
        Optional<User> found = find(identifier).filter(u -> u.getStatus() != UserStatus.DELETED);
        String hash = found.map(User::getPasswordHash).orElse(timingDummyHash);
        boolean matches = rawPassword != null && passwordEncoder.matches(rawPassword, hash);
        if (found.isEmpty() || !matches) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        User user = found.get();
        assertInGoodStanding(user.getStatus());
        return user.toAccount();
    }

    @Transactional
    public UserAccount markContactVerified(UUID userId, ContactIdentifier.Type channel) {
        User user = require(userId);
        user.markVerified(channel, clock.instant());
        UserAccount account = user.toAccount();
        if (channel == ContactIdentifier.Type.PHONE) {
            users.flush();
            hiddenContacts.recordVerifiedPhone(userId, account.phone());
        }
        return account;
    }

    @Transactional
    public void recordLogin(UUID userId) {
        require(userId).recordLogin(clock.instant());
    }

    @Transactional
    public void changePassword(UUID userId, String rawPassword) {
        PasswordPolicy.validate(rawPassword, "newPassword");
        require(userId).changePasswordHash(passwordEncoder.encode(rawPassword));
    }

    /** Re-checks the password before sensitive actions such as deleting the account. */
    @Transactional(readOnly = true)
    public void confirmPassword(UUID userId, String rawPassword) {
        User user = require(userId);
        if (rawPassword == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "The password is incorrect.");
        }
    }

    /** Moderation: SUSPENDED, BANNED or back to ACTIVE. Deleted accounts can't be changed. */
    @Transactional
    public void setStatusByModerator(UUID userId, UserStatus status) {
        User user = users.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (user.getStatus() == UserStatus.DELETED) {
            throw new ApiException(ErrorCode.CONFLICT, "This account was deleted.");
        }
        user.moderate(status);
        // Flushed now: callers read the new status back with SQL in the same transaction.
        users.flush();
    }

    /** Hides the account everywhere until the user signs in again. */
    @Transactional
    public void deactivate(UUID userId) {
        require(userId).deactivate(clock.instant());
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> findAccount(ContactIdentifier identifier) {
        return find(identifier).filter(u -> u.getStatus() != UserStatus.DELETED).map(User::toAccount);
    }

    @Transactional(readOnly = true)
    public UserAccount getAccount(UUID userId) {
        return require(userId).toAccount();
    }

    /**
     * Whether a valid access token may still be used: only ACTIVE accounts. Checked on every request, so a
     * suspension, ban, deactivation or deletion takes effect at once instead of when the token expires.
     */
    @Transactional(readOnly = true)
    public boolean mayUseApi(UUID userId) {
        return users.findStatus(userId).map(s -> s == UserStatus.ACTIVE).orElse(false);
    }

    /** Throws if the account may not hold a session (suspended, banned or deleted). */
    public static void assertInGoodStanding(UserStatus status) {
        switch (status) {
            case SUSPENDED -> throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
            case BANNED -> throw new ApiException(ErrorCode.ACCOUNT_BANNED);
            case DELETED -> throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
            default -> {
                // PENDING_VERIFICATION, ACTIVE and DEACTIVATED may sign in.
            }
        }
    }

    private Optional<User> find(ContactIdentifier identifier) {
        return identifier.type() == ContactIdentifier.Type.EMAIL
                ? users.findByEmail(identifier.value())
                : users.findByPhoneE164(identifier.value());
    }

    private User require(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
    }
}
