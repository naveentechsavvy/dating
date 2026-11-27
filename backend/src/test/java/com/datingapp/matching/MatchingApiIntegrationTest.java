package com.datingapp.matching;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.People;
import com.datingapp.support.People.Spec;
import com.datingapp.support.RecordingOtpDelivery;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MatchingApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    @Autowired
    private JdbcTemplate jdbc;

    private People people;

    @BeforeEach
    void setUp() {
        people = new People(mvc, otp);
    }

    // ---------------------------------------------------------------- discovery rules

    @Test
    void discoverAppliesBothPeoplesPreferences() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN").ages(25, 35));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").age(30).kmNorth(3));
        Session onlyMen = people.create(Spec.of("Arun", "MAN", "MAN").age(30).kmNorth(1));
        Session tooOld = people.create(Spec.of("Vikram", "MAN", "WOMAN").age(45).kmNorth(1));
        Session wantsYounger = people.create(Spec.of("Kiran", "MAN", "WOMAN").age(29).ages(18, 25).kmNorth(1));
        Session farAway = people.create(Spec.of("Dev", "MAN", "WOMAN").age(30).kmNorth(120));

        List<String> seen = people.discoverIds(asha);

        assertThat(seen).containsExactly(ravi.userId())
                .doesNotContain(onlyMen.userId(), tooOld.userId(), wantsYounger.userId(), farAway.userId());
    }

    @Test
    void cardsExplainCompatibilityAndHidePreciseData() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").age(29).kmNorth(3));

        people.getAs(asha, "/api/v1/discover")
                .andExpect(jsonPath("$.data[0].userId").value(ravi.userId()))
                .andExpect(jsonPath("$.data[0].age").value(29))
                .andExpect(jsonPath("$.data[0].distance").value("Less than 5 km away"))
                .andExpect(jsonPath("$.data[0].photos", hasSize(1)))
                .andExpect(jsonPath("$.data[0].interests[0].shared").value(true))
                // 3 shared interests (24) + same goal (25) + under 5 km (20) + 1 year apart (15)
                .andExpect(jsonPath("$.data[0].compatibility.score").value(84))
                .andExpect(jsonPath("$.data[0].compatibility.reasons", hasItem(startsWith("You both like"))))
                .andExpect(jsonPath("$.data[0].compatibility.reasons",
                        hasItem("You both want a long-term relationship")))
                .andExpect(jsonPath("$.data[0].latitude").doesNotExist());

        // When Ravi hides his age and distance, neither appears, not even through a reason.
        jdbc.update("UPDATE user_profiles SET show_age = false, show_distance = false WHERE user_id = ?",
                UUID.fromString(ravi.userId()));
        people.getAs(asha, "/api/v1/discover")
                .andExpect(jsonPath("$.data[0].age").doesNotExist())
                .andExpect(jsonPath("$.data[0].distance").doesNotExist())
                .andExpect(jsonPath("$.data[0].compatibility.reasons", hasSize(2)));
    }

    @Test
    void incompleteProfileCannotDiscoverOrSwipe() throws Exception {
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN"));
        Session newcomer = new AuthFlow(mvc, otp).newUser();

        people.getAs(newcomer, "/api/v1/discover")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PROFILE_INCOMPLETE"));
        people.swipe(newcomer, ravi.userId(), "LIKE")
                .andExpect(jsonPath("$.error.code").value("PROFILE_INCOMPLETE"));
    }

    // ---------------------------------------------------------------- swipes and matches

    @Test
    void mutualLikeCreatesExactlyOneMatch() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));

        people.swipe(asha, ravi.userId(), "LIKE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matched").value(false));
        // Ravi sees that someone likes him. Without Premium the list shows the count only, never who.
        people.getAs(ravi, "/api/v1/likes/received")
                .andExpect(jsonPath("$.data.count").value(1))
                .andExpect(jsonPath("$.data.locked").value(true))
                .andExpect(jsonPath("$.data.profiles", hasSize(0)));
        String matchId = JsonPath.read(people.swipe(ravi, asha.userId(), "LIKE")
                .andExpect(jsonPath("$.data.matched").value(true))
                .andReturn().getResponse().getContentAsString(), "$.data.matchId");

        people.getAs(asha, "/api/v1/matches")
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].matchId").value(matchId))
                .andExpect(jsonPath("$.data[0].profile.userId").value(ravi.userId()));
        people.getAs(ravi, "/api/v1/likes/received").andExpect(jsonPath("$.data.count").value(0));
        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM matches WHERE id = ?", Integer.class,
                UUID.fromString(matchId))).isEqualTo(1);
    }

    @Test
    void swipeRulesAreEnforcedByTheServer() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));

        people.swipe(asha, asha.userId(), "LIKE")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("targetUserId"));
        people.swipe(asha, UUID.randomUUID().toString(), "LIKE").andExpect(status().isNotFound());
        people.swipe(asha, ravi.userId(), "PASS").andExpect(status().isOk());
        people.swipe(asha, ravi.userId(), "LIKE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_SWIPED"));
        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
    }

    @Test
    void unmatchEndsTheMatchForBothAndOnlyParticipantsCanDoIt() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        Session stranger = people.create(Spec.of("Meera", "WOMAN", "MAN").kmNorth(1));
        people.swipe(asha, ravi.userId(), "LIKE");
        String matchId = JsonPath.read(people.swipe(ravi, asha.userId(), "LIKE")
                .andReturn().getResponse().getContentAsString(), "$.data.matchId");

        mvc.perform(delete("/api/v1/matches/" + matchId).header(HttpHeaders.AUTHORIZATION, stranger.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/matches/" + matchId).header(HttpHeaders.AUTHORIZATION, asha.bearer()))
                .andExpect(status().isOk());

        people.getAs(ravi, "/api/v1/matches").andExpect(jsonPath("$.data", hasSize(0)));
        mvc.perform(delete("/api/v1/matches/" + matchId).header(HttpHeaders.AUTHORIZATION, ravi.bearer()))
                .andExpect(status().isNotFound());
        assertThat(people.discoverIds(ravi)).doesNotContain(asha.userId());
    }

    // ---------------------------------------------------------------- privacy and safety rules

    @Test
    void blockedPeopleDisappearEverywhereInBothDirections() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        String raviPhoto = firstPhotoPath(asha);
        people.getAs(asha, raviPhoto).andExpect(status().isOk());

        // Blocking arrives as an API in Phase 6; the rule must already hold.
        jdbc.update("INSERT INTO blocks (blocker_id, blocked_id) VALUES (?, ?)",
                UUID.fromString(ravi.userId()), UUID.fromString(asha.userId()));

        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        assertThat(people.discoverIds(ravi)).doesNotContain(asha.userId());
        people.swipe(asha, ravi.userId(), "LIKE").andExpect(status().isNotFound());
        people.getAs(asha, "/api/v1/users/" + ravi.userId()).andExpect(status().isNotFound());
        people.getAs(asha, raviPhoto).andExpect(status().isNotFound());
    }

    @Test
    void hiddenProfilesAndMatchOnlyPhotosNeedAMatch() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        String raviPhoto = firstPhotoPath(asha);
        UUID raviId = UUID.fromString(ravi.userId());

        jdbc.update("UPDATE user_photos SET privacy = 'MATCHES_ONLY' WHERE user_id = ?", raviId);
        people.getAs(asha, raviPhoto).andExpect(status().isNotFound());
        people.getAs(asha, "/api/v1/discover").andExpect(jsonPath("$.data[0].photos", hasSize(0)));

        jdbc.update("UPDATE user_profiles SET visibility = 'HIDDEN' WHERE user_id = ?", raviId);
        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        people.getAs(asha, "/api/v1/users/" + ravi.userId()).andExpect(status().isNotFound());

        // A hidden user can still like someone, which lets that person see and answer them.
        people.swipe(ravi, asha.userId(), "LIKE").andExpect(status().isOk());
        people.getAs(asha, "/api/v1/users/" + ravi.userId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likedYou").value(true));
        people.swipe(asha, ravi.userId(), "LIKE").andExpect(jsonPath("$.data.matched").value(true));

        people.getAs(asha, raviPhoto).andExpect(status().isOk());
        people.getAs(asha, "/api/v1/users/" + ravi.userId())
                .andExpect(jsonPath("$.data.matchId").exists())
                .andExpect(jsonPath("$.data.profile.photos", hasSize(1)));
    }

    @Test
    void suspendedAccountsAreNotShown() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", UUID.fromString(ravi.userId()));

        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        people.swipe(asha, ravi.userId(), "LIKE").andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- daily picks

    @Test
    void dailyPicksStayTheSameAllDayAndAnsweredPicksDropOut() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        Session sam = people.create(Spec.of("Sam", "MAN", "WOMAN").kmNorth(4).interestOffset(10));

        people.getAs(asha, "/api/v1/recommendations/daily")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.picks", hasSize(2)))
                // Ravi shares Asha's interests, so he ranks first.
                .andExpect(jsonPath("$.data.picks[0].userId").value(ravi.userId()));

        // Someone new joining later does not change today's picks.
        people.create(Spec.of("Late", "MAN", "WOMAN").kmNorth(1));
        people.swipe(asha, ravi.userId(), "PASS");

        people.getAs(asha, "/api/v1/recommendations/daily")
                .andExpect(jsonPath("$.data.picks", hasSize(1)))
                .andExpect(jsonPath("$.data.picks[0].userId").value(sam.userId()));
        assertThat(jdbc.queryForObject(
                "SELECT status FROM daily_recommendations WHERE user_id = ? AND candidate_id = ?", String.class,
                UUID.fromString(asha.userId()), UUID.fromString(ravi.userId()))).isEqualTo("PASSED");
    }

    /** The first photo path of the first person in the viewer's discover feed. */
    private String firstPhotoPath(Session viewer) throws Exception {
        String body = people.getAs(viewer, "/api/v1/discover").andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data[0].photos[0].url");
    }
}
