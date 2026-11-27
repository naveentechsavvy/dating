package com.datingapp.explore;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A 0-100 compatibility score with human-readable reasons. Every point comes from something both people
 * told us, so the reasons always explain the score:
 * <ul>
 *   <li>shared interests: 8 points each, up to 40;</li>
 *   <li>relationship goals: 25 if the same, 12 if compatible (e.g. "long-term" and "long-term, open to short");</li>
 *   <li>distance: 20 under 5 km, 15 under 15 km, 10 under 30 km, otherwise 5;</li>
 *   <li>age gap: 15 within 2 years, 10 within 5, 5 within 10.</li>
 * </ul>
 * Reasons never reveal what the other person hid: no distance reason when they hide distance, and no
 * age reason when they hide their age.
 */
final class CompatibilityScorer {

    static final int MAX_REASONS = 3;

    private static final Map<String, String> GOAL_PHRASES = Map.of(
            "MARRIAGE", "You're both looking for marriage",
            "LONG_TERM", "You both want a long-term relationship",
            "LONG_TERM_OPEN_TO_SHORT", "You both want something long-term",
            "SHORT_TERM_OPEN_TO_LONG", "You both want something casual that could grow",
            "SHORT_TERM", "You both want something short-term",
            "FRIENDSHIP", "You're both looking for new friends",
            "UNSURE", "You're both still figuring it out");

    private static final Set<Set<String>> COMPATIBLE_GOALS = Set.of(
            Set.of("MARRIAGE", "LONG_TERM"),
            Set.of("LONG_TERM", "LONG_TERM_OPEN_TO_SHORT"),
            Set.of("SHORT_TERM", "SHORT_TERM_OPEN_TO_LONG"),
            Set.of("LONG_TERM_OPEN_TO_SHORT", "SHORT_TERM_OPEN_TO_LONG"));

    private CompatibilityScorer() {
    }

    record Person(String relationshipGoal, LocalDate birthDate) {
    }

    record Result(int score, List<String> reasons) {
    }

    private record Reason(int points, String text) {
    }

    /**
     * @param sharedInterestNames interests both people chose, already sorted for display
     * @param distanceMeters      null when either location is unknown
     * @param candidateShowsDistance / candidateShowsAge the candidate's privacy choices
     */
    static Result score(Person viewer, Person candidate, List<String> sharedInterestNames, Double distanceMeters,
                        boolean candidateShowsDistance, boolean candidateShowsAge, LocalDate today) {
        int total = 0;
        List<Reason> reasons = new ArrayList<>();

        int shared = sharedInterestNames.size();
        if (shared > 0) {
            int points = Math.min(shared, 5) * 8;
            total += points;
            reasons.add(new Reason(points, "You both like " + joinNames(sharedInterestNames)));
        }

        String a = viewer.relationshipGoal();
        String b = candidate.relationshipGoal();
        if (a != null && b != null) {
            if (a.equals(b)) {
                total += 25;
                reasons.add(new Reason(25, GOAL_PHRASES.get(a)));
            } else if (COMPATIBLE_GOALS.contains(Set.of(a, b))) {
                total += 12;
                reasons.add(new Reason(12, "You want similar things"));
            }
        }

        if (distanceMeters != null) {
            double km = distanceMeters / 1000.0;
            int points = km < 5 ? 20 : km < 15 ? 15 : km < 30 ? 10 : 5;
            total += points;
            if (candidateShowsDistance && km < 15) {
                reasons.add(new Reason(points, km < 5 ? "Lives less than 5 km away" : "Lives nearby"));
            }
        }

        if (viewer.birthDate() != null && candidate.birthDate() != null) {
            int gap = Math.abs(Period.between(viewer.birthDate(), candidate.birthDate()).getYears());
            int points = gap <= 2 ? 15 : gap <= 5 ? 10 : gap <= 10 ? 5 : 0;
            total += points;
            if (candidateShowsAge && gap <= 2) {
                reasons.add(new Reason(points, "Close in age"));
            }
        }

        List<String> top = reasons.stream()
                .sorted(Comparator.comparingInt(Reason::points).reversed())
                .limit(MAX_REASONS)
                .map(Reason::text)
                .toList();
        return new Result(Math.min(total, 100), top);
    }

    private static String joinNames(List<String> names) {
        List<String> shown = names.subList(0, Math.min(names.size(), 3));
        String joined = shown.size() == 1 ? shown.get(0)
                : String.join(", ", shown.subList(0, shown.size() - 1)) + " and " + shown.getLast();
        int more = names.size() - shown.size();
        return more > 0 ? joined + " (+" + more + " more)" : joined;
    }
}
