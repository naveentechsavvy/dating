package com.datingapp.profile;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Profile prompts ("My perfect Sunday is…") and each person's answers (up to 3, in order). */
@Repository
class PromptRepository {

    private final NamedParameterJdbcTemplate jdbc;

    PromptRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Prompt(long id, String text, String category, boolean active) {
    }

    record Answer(long promptId, String prompt, String answer) {
    }

    List<Prompt> prompts(boolean activeOnly) {
        return jdbc.query("SELECT id, text, category, active FROM profile_prompts"
                        + (activeOnly ? " WHERE active" : "") + " ORDER BY category NULLS LAST, text",
                new MapSqlParameterSource(),
                (rs, i) -> new Prompt(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)));
    }

    int countActive(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        Integer n = jdbc.queryForObject("SELECT count(*) FROM profile_prompts WHERE active AND id IN (:ids)",
                new MapSqlParameterSource("ids", ids), Integer.class);
        return n == null ? 0 : n;
    }

    long insert(String text, String category, boolean active) {
        Long id = jdbc.queryForObject("""
                INSERT INTO profile_prompts (text, category, active) VALUES (:text, :category, :active) RETURNING id""",
                new MapSqlParameterSource("text", text).addValue("category", category).addValue("active", active),
                Long.class);
        return id == null ? 0 : id;
    }

    boolean update(long id, String text, String category, boolean active) {
        return jdbc.update("""
                UPDATE profile_prompts SET text = :text, category = :category, active = :active, updated_at = now()
                 WHERE id = :id""",
                new MapSqlParameterSource("id", id).addValue("text", text).addValue("category", category)
                        .addValue("active", active)) == 1;
    }

    boolean textTaken(String text, Long exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM profile_prompts
                                WHERE lower(text) = lower(:text) AND (CAST(:except AS bigint) IS NULL OR id <> :except))""",
                new MapSqlParameterSource("text", text).addValue("except", exceptId), Boolean.class));
    }

    /** Answers per user, in the order they chose. */
    Map<UUID, List<Answer>> answersOf(Collection<UUID> userIds) {
        Map<UUID, List<Answer>> result = new LinkedHashMap<>();
        if (userIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT a.user_id, p.id, p.text, a.answer FROM user_prompt_answers a
                  JOIN profile_prompts p ON p.id = a.prompt_id
                 WHERE a.user_id IN (:ids)
                 ORDER BY a.user_id, a.position""", new MapSqlParameterSource("ids", userIds),
                rs -> {
                    result.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                            .add(new Answer(rs.getLong(2), rs.getString(3), rs.getString(4)));
                });
        return result;
    }

    void replaceAnswers(UUID userId, List<Map.Entry<Long, String>> answers) {
        MapSqlParameterSource user = new MapSqlParameterSource("u", userId);
        jdbc.update("DELETE FROM user_prompt_answers WHERE user_id = :u", user);
        for (int position = 0; position < answers.size(); position++) {
            Map.Entry<Long, String> a = answers.get(position);
            jdbc.update("""
                    INSERT INTO user_prompt_answers (user_id, prompt_id, answer, position)
                    VALUES (:u, :prompt, :answer, :position)""",
                    new MapSqlParameterSource("u", userId).addValue("prompt", a.getKey())
                            .addValue("answer", a.getValue()).addValue("position", position));
        }
    }

    /** Whether the user currently shows an answer to this prompt (a like can comment on it). */
    boolean hasAnswer(UUID userId, long promptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM user_prompt_answers WHERE user_id = :u AND prompt_id = :p)""",
                new MapSqlParameterSource("u", userId).addValue("p", promptId), Boolean.class));
    }
}
