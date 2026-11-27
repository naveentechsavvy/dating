package com.datingapp.explore;

import com.datingapp.explore.CompatibilityScorer.Person;
import com.datingapp.explore.CompatibilityScorer.Result;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CompatibilityScorerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 23);
    private static final LocalDate BORN_1998 = LocalDate.of(1998, 5, 1);

    @Test
    void perfectMatchScoresOneHundredWithTopThreeReasons() {
        Result r = CompatibilityScorer.score(new Person("LONG_TERM", BORN_1998), new Person("LONG_TERM", BORN_1998),
                List.of("Coffee", "Hiking", "Reading", "Travel", "Yoga"), 1_000.0, true, true, TODAY);

        assertThat(r.score()).isEqualTo(100);
        assertThat(r.reasons()).containsExactly(
                "You both like Coffee, Hiking and Reading (+2 more)",
                "You both want a long-term relationship",
                "Lives less than 5 km away");
    }

    @Test
    void nothingInCommonScoresOnlyForDistance() {
        Result r = CompatibilityScorer.score(new Person("LONG_TERM", LocalDate.of(1980, 1, 1)),
                new Person("SHORT_TERM", BORN_1998), List.of(), 80_000.0, true, true, TODAY);

        assertThat(r.score()).isEqualTo(5);
        assertThat(r.reasons()).isEmpty();
    }

    @Test
    void compatibleGoalsGetPartialCredit() {
        Result r = CompatibilityScorer.score(new Person("LONG_TERM", null), new Person("LONG_TERM_OPEN_TO_SHORT", null),
                List.of(), null, true, true, TODAY);

        assertThat(r.score()).isEqualTo(12);
        assertThat(r.reasons()).containsExactly("You want similar things");
    }

    @Test
    void hiddenDistanceAndAgeNeverAppearInReasons() {
        Result r = CompatibilityScorer.score(new Person(null, BORN_1998), new Person(null, BORN_1998),
                List.of("Coffee"), 500.0, false, false, TODAY);

        assertThat(r.reasons()).containsExactly("You both like Coffee");
        assertThat(r.score()).isEqualTo(8 + 20 + 15);
    }

    @Test
    void distanceBucketsNeverGiveExactFigures() {
        assertThat(DistanceBuckets.describe(1_200.0)).isEqualTo("Less than 2 km away");
        assertThat(DistanceBuckets.describe(30_000.0)).isEqualTo("Less than 50 km away");
        assertThat(DistanceBuckets.describe(250_000.0)).isEqualTo("More than 100 km away");
        assertThat(DistanceBuckets.describe(null)).isNull();
    }
}
