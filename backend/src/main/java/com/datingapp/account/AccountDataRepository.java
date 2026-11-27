package com.datingapp.account;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Account deletion and data export across all modules' tables.
 *
 * <p>This is the one place that writes to other modules' tables, on purpose: deleting an account must happen
 * in a single transaction, so a failure can never leave half an account behind (for example a profile still
 * discoverable after its photos were removed). Every table that holds personal data is listed here.
 */
@Repository
class AccountDataRepository {

    private final NamedParameterJdbcTemplate jdbc;

    AccountDataRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Storage objects to remove after the database deletion commits. */
    List<String> objectKeys(UUID userId) {
        MapSqlParameterSource p = new MapSqlParameterSource("u", userId);
        List<String> keys = new ArrayList<>(jdbc.queryForList(
                "SELECT object_key FROM user_photos WHERE user_id = :u", p, String.class));
        keys.addAll(jdbc.queryForList("""
                SELECT a.object_key FROM message_attachments a
                  JOIN messages m ON m.id = a.message_id
                  JOIN matches mt ON mt.id = m.match_id
                 WHERE mt.user_low_id = :u OR mt.user_high_id = :u""", p, String.class));
        keys.addAll(jdbc.queryForList(
                "SELECT selfie_object_key FROM verification_requests WHERE user_id = :u", p, String.class));
        return keys;
    }

    /**
     * Removes the person's data and anonymises the account row. Conversations are removed for both people,
     * because they contain the deleted person's messages. Kept: the anonymised {@code users} row (so reports
     * and moderation history stay linked), payment records (legal and accounting duty), and reports filed
     * about or by the person (their {@code evidence_snapshot} keeps what moderators need).
     */
    void deleteAndAnonymise(UUID userId, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("u", userId).addValue("now", Timestamp.from(now));
        // Messages and attachments go with their matches (ON DELETE CASCADE).
        jdbc.update("DELETE FROM matches WHERE user_low_id = :u OR user_high_id = :u", p);
        jdbc.update("DELETE FROM swipes WHERE swiper_id = :u OR target_id = :u", p);
        jdbc.update("DELETE FROM blocks WHERE blocker_id = :u OR blocked_id = :u", p);
        jdbc.update("DELETE FROM daily_recommendations WHERE user_id = :u OR candidate_id = :u", p);
        for (String table : List.of("notifications", "device_tokens", "refresh_tokens", "otp_challenges", "consents",
                "user_interests", "user_prompt_answers", "hidden_contacts", "user_photos", "user_preferences", "user_profiles",
                "verification_requests")) {
            jdbc.update("DELETE FROM " + table + " WHERE user_id = :u", p);
        }
        jdbc.update("""
                UPDATE users SET email = NULL, phone_e164 = NULL, phone_hash = NULL, password_hash = '!deleted', status = 'DELETED',
                       email_verified_at = NULL, phone_verified_at = NULL, deleted_at = :now, updated_at = :now
                 WHERE id = :u""", p);
        jdbc.update("""
                INSERT INTO audit_logs (actor_type, actor_id, action, entity_type, entity_id, created_at)
                VALUES ('USER', :u, 'ACCOUNT_DELETED', 'USER', CAST(:u AS text), :now)""", p);
    }

    /** Everything stored about the person, as one JSON document built by PostgreSQL. */
    String exportJson(UUID userId) {
        return jdbc.queryForObject("""
                SELECT json_build_object(
                  'exportedAt', now(),
                  'account', (SELECT json_build_object('id', id, 'email', email, 'phone', phone_e164, 'status', status,
                                  'emailVerifiedAt', email_verified_at, 'phoneVerifiedAt', phone_verified_at,
                                  'createdAt', created_at, 'lastLoginAt', last_login_at)
                                FROM users WHERE id = :u),
                  'consents', (SELECT COALESCE(json_agg(json_build_object('type', consent_type, 'policyVersion',
                                  policy_version, 'grantedAt', granted_at, 'withdrawnAt', withdrawn_at)), '[]')
                                 FROM consents WHERE user_id = :u),
                  'profile', (SELECT json_build_object('displayName', display_name, 'birthDate', birth_date,
                                  'gender', gender, 'bio', bio, 'education', education, 'profession', profession,
                                  'relationshipGoal', relationship_goal, 'city', city,
                                  'approximateLatitude', ST_Y(location::geometry),
                                  'approximateLongitude', ST_X(location::geometry),
                                  'visibility', visibility, 'showAge', show_age, 'showDistance', show_distance,
                                  'verified', is_verified, 'createdAt', created_at)
                                FROM user_profiles WHERE user_id = :u),
                  'preferences', (SELECT json_build_object('minAge', min_age, 'maxAge', max_age,
                                      'maxDistanceKm', max_distance_km, 'interestedIn', interested_in,
                                      'relationshipGoals', relationship_goals)
                                    FROM user_preferences WHERE user_id = :u),
                  'interests', (SELECT COALESCE(json_agg(i.name ORDER BY i.name), '[]')
                                  FROM user_interests ui JOIN interests i ON i.id = ui.interest_id WHERE ui.user_id = :u),
                  'prompts', (SELECT COALESCE(json_agg(json_build_object('prompt', p.text, 'answer', a.answer)
                                ORDER BY a.position), '[]')
                                FROM user_prompt_answers a JOIN profile_prompts p ON p.id = a.prompt_id
                               WHERE a.user_id = :u),
                  'hiddenContactsCount', (SELECT count(*) FROM hidden_contacts WHERE user_id = :u),
                  'photos', (SELECT COALESCE(json_agg(json_build_object('id', id, 'position', position,
                                 'privacy', privacy, 'moderationStatus', moderation_status, 'uploadedAt', created_at)
                                 ORDER BY position), '[]') FROM user_photos WHERE user_id = :u),
                  'swipes', (SELECT COALESCE(json_agg(json_build_object('targetUserId', target_id, 'action', action,
                                 'superLike', is_super, 'comment', comment, 'at', created_at) ORDER BY created_at), '[]') FROM swipes WHERE swiper_id = :u),
                  'matches', (SELECT COALESCE(json_agg(json_build_object('matchId', id, 'status', status,
                                  'matchedAt', created_at, 'unmatchedAt', unmatched_at) ORDER BY created_at), '[]')
                                FROM matches WHERE user_low_id = :u OR user_high_id = :u),
                  'messagesSent', (SELECT COALESCE(json_agg(json_build_object('matchId', match_id, 'type', type,
                                       'body', body, 'sentAt', created_at) ORDER BY created_at), '[]')
                                     FROM messages WHERE sender_id = :u AND deleted_at IS NULL),
                  'reactionsGiven', (SELECT COALESCE(json_agg(json_build_object('messageId', message_id,
                                         'emoji', emoji, 'at', created_at) ORDER BY created_at), '[]')
                                       FROM message_reactions WHERE user_id = :u),
                  'blockedUsers', (SELECT COALESCE(json_agg(json_build_object('userId', blocked_id, 'at', created_at)),
                                       '[]') FROM blocks WHERE blocker_id = :u),
                  'reportsFiled', (SELECT COALESCE(json_agg(json_build_object('reportedUserId', reported_user_id,
                                       'reason', reason, 'details', details, 'status', status, 'at', created_at)),
                                       '[]') FROM reports WHERE reporter_id = :u),
                  'verificationRequests', (SELECT COALESCE(json_agg(json_build_object('status', status,
                                               'submittedAt', created_at, 'reviewedAt', reviewed_at)), '[]')
                                             FROM verification_requests WHERE user_id = :u),
                  'subscriptions', (SELECT COALESCE(json_agg(json_build_object('plan', p.code, 'status', s.status,
                                        'startsAt', s.starts_at, 'endsAt', s.ends_at)), '[]')
                                      FROM premium_subscriptions s JOIN premium_plans p ON p.id = s.plan_id
                                     WHERE s.user_id = :u)
                )::text""", new MapSqlParameterSource("u", userId), String.class);
    }
}
