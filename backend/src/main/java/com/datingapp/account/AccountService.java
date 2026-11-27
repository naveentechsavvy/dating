package com.datingapp.account;

import com.datingapp.auth.SessionService;
import com.datingapp.media.ObjectStorage;
import com.datingapp.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** Deactivating, deleting and exporting your own account. */
@Service
public class AccountService {

    private final UserService users;
    private final SessionService sessions;
    private final AccountDataRepository data;
    private final ObjectStorage storage;
    private final JsonMapper json;
    private final Clock clock;

    AccountService(UserService users, SessionService sessions, AccountDataRepository data, ObjectStorage storage,
                   JsonMapper json, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.data = data;
        this.storage = storage;
        this.json = json;
        this.clock = clock;
    }

    /** Hides the profile everywhere and signs out all devices. Signing in again reactivates it. */
    @Transactional
    public void deactivate(UUID userId) {
        users.deactivate(userId);
        sessions.endAllSessions(userId);
    }

    /**
     * Permanently deletes the account after re-checking the password. Database changes happen in one
     * transaction; stored files (photos, voice messages, selfies) are removed once it commits.
     */
    @Transactional
    public void delete(UUID userId, String password) {
        users.confirmPassword(userId, password);
        List<String> keys = data.objectKeys(userId);
        data.deleteAndAnonymise(userId, clock.instant());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                keys.forEach(storage::deleteQuietly);
            }
        });
    }

    /** A copy of everything stored about the user (photos as metadata; download them in the app). */
    @Transactional(readOnly = true)
    public JsonNode export(UUID userId) {
        return json.readTree(data.exportJson(userId));
    }
}
