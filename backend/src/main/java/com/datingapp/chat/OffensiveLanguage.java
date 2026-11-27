package com.datingapp.chat;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Spots messages that are likely hurtful (insults, threats, abuse) using the word list in
 * {@code moderation/offensive-words.txt}. It is a nudge, not a filter: the app asks "Are you sure?" and the
 * sender may still send it. It can't understand context, so it only ever warns.
 */
@Component
class OffensiveLanguage {

    private final Pattern pattern;

    OffensiveLanguage() {
        this(load());
    }

    OffensiveLanguage(List<String> terms) {
        // Whole words or phrases: "pig" matches "you pig" but not "pigeon". Spaces in phrases match any whitespace.
        String alternatives = String.join("|", terms.stream()
                .map(t -> Pattern.quote(t).replace(" ", "\\E\\s+\\Q"))
                .toList());
        this.pattern = Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + alternatives + ")(?![\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    boolean isLikelyHurtful(String text) {
        return text != null && pattern.matcher(text).find();
    }

    private static List<String> load() {
        try {
            String content = new ClassPathResource("moderation/offensive-words.txt")
                    .getContentAsString(StandardCharsets.UTF_8);
            return content.lines()
                    .map(String::strip)
                    .filter(l -> !l.isEmpty() && !l.startsWith("#"))
                    .map(l -> l.toLowerCase(Locale.ROOT))
                    .distinct()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Missing moderation/offensive-words.txt", e);
        }
    }
}
