package com.datingapp.profile;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.RecordingOtpDelivery;
import com.datingapp.support.TestImages;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProfileApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    private Session user;

    @BeforeEach
    void setUp() throws Exception {
        user = new AuthFlow(mvc, otp).newUser();
    }

    @Test
    void newUserHasEmptyProfileWithNothingComplete() throws Exception {
        mvc.perform(get("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(user.userId()))
                .andExpect(jsonPath("$.data.basics").doesNotExist())
                .andExpect(jsonPath("$.data.photos", hasSize(0)))
                .andExpect(jsonPath("$.data.completion.basics").value(false))
                .andExpect(jsonPath("$.data.completion.complete").value(false));
    }

    @Test
    void profileEndpointsRequireAuthentication() throws Exception {
        mvc.perform(get("/api/v1/me/profile")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/interests")).andExpect(status().isUnauthorized());
    }

    @Test
    void underageBasicsAreRejected() throws Exception {
        LocalDate seventeen = LocalDate.now().minusYears(18).plusDays(1);
        putBasics(user, seventeen)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("AGE_REQUIREMENT_NOT_MET"));
    }

    @Test
    void basicsAreSavedTrimmedWithComputedAge() throws Exception {
        putBasics(user, LocalDate.now().minusYears(25))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.basics.displayName").value("Asha"))
                .andExpect(jsonPath("$.data.basics.age").value(25))
                .andExpect(jsonPath("$.data.basics.gender").value("WOMAN"))
                .andExpect(jsonPath("$.data.basics.education").doesNotExist())
                .andExpect(jsonPath("$.data.completion.basics").value(true));
    }

    @Test
    void locationNeedsBasicsAndIsRoundedToAboutOneKilometre() throws Exception {
        putLocation(user).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PROFILE_NOT_FOUND"));

        putBasics(user, LocalDate.now().minusYears(30)).andExpect(status().isOk());
        putLocation(user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.location.latitude").value(13.08))
                .andExpect(jsonPath("$.data.location.longitude").value(80.27))
                .andExpect(jsonPath("$.data.location.city").value("Chennai"));
    }

    @Test
    void interestsMustBeBetweenThreeAndTenValidEntries() throws Exception {
        List<Integer> ids = interestIds();
        assertThat(ids).hasSizeGreaterThan(10);

        putInterests(user, ids.subList(0, 2)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("interestIds"));
        putInterests(user, List.of(ids.get(0), ids.get(1), 999_999)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INTEREST"));
        putInterests(user, ids.subList(0, 3)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.interests", hasSize(3)))
                .andExpect(jsonPath("$.data.completion.interests").value(true));
        // Replacing, not appending.
        putInterests(user, ids.subList(3, 7)).andExpect(jsonPath("$.data.interests", hasSize(4)));
    }

    @Test
    void preferencesAreValidated() throws Exception {
        putPreferences(user, 40, 30).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("maxAge"));
        putPreferences(user, 17, 30).andExpect(status().isBadRequest());

        putPreferences(user, 24, 35)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preferences.minAge").value(24))
                .andExpect(jsonPath("$.data.preferences.interestedIn[0]").value("MAN"))
                .andExpect(jsonPath("$.data.preferences.relationshipGoals", hasSize(1)));
    }

    @Test
    void photosCanBeUploadedViewedReorderedAndDeleted() throws Exception {
        String first = uploadPhoto(user, TestImages.png(400, 300)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].primary").value(true))
                .andExpect(jsonPath("$.data[0].moderationStatus").value("PENDING"))
                .andExpect(jsonPath("$.data[0].url", startsWith("/api/v1/photos/")))
                .andReturn().getResponse().getContentAsString();
        String firstId = JsonPath.read(first, "$.data[0].id");

        MvcResult second = uploadPhoto(user, TestImages.jpeg(300, 500)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[1].primary").value(false))
                .andReturn();
        String secondId = JsonPath.read(second.getResponse().getContentAsString(), "$.data[1].id");

        // The owner can fetch the (re-encoded) image.
        mvc.perform(get("/api/v1/photos/" + firstId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=86400, private"));

        // Making the second photo the main one.
        mvc.perform(put("/api/v1/me/photos/order").header(HttpHeaders.AUTHORIZATION, user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"photoIds\": [\"%s\", \"%s\"]}".formatted(secondId, firstId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(secondId))
                .andExpect(jsonPath("$.data[0].primary").value(true))
                .andExpect(jsonPath("$.data[1].primary").value(false));

        // Deleting the main photo promotes the next one.
        mvc.perform(delete("/api/v1/me/photos/" + secondId).header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(firstId))
                .andExpect(jsonPath("$.data[0].position").value(0))
                .andExpect(jsonPath("$.data[0].primary").value(true));
    }

    @Test
    void otherUsersCannotSeeOrChangeMyPhotos() throws Exception {
        Session other = new AuthFlow(mvc, otp).newUser();
        String body = uploadPhoto(user, TestImages.png(400, 400)).andReturn().getResponse().getContentAsString();
        String photoId = JsonPath.read(body, "$.data[0].id");

        mvc.perform(get("/api/v1/photos/" + photoId).header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/me/photos/" + photoId).header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/photos/" + photoId)).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidUploadsAreRejected() throws Exception {
        uploadPhoto(user, "definitely not an image".getBytes())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMAGE"));
        uploadPhoto(user, TestImages.png(100, 100))
                .andExpect(jsonPath("$.error.code").value("INVALID_IMAGE"));
    }

    @Test
    void atMostSixPhotos() throws Exception {
        byte[] image = TestImages.png(220, 220);
        for (int i = 0; i < 6; i++) {
            uploadPhoto(user, image).andExpect(status().isCreated());
        }
        uploadPhoto(user, image)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PHOTO_LIMIT_REACHED"));
    }

    @Test
    void profileBecomesCompleteOnlyWhenEveryStepIsDone() throws Exception {
        putBasics(user, LocalDate.now().minusYears(28)).andExpect(status().isOk());
        putLocation(user).andExpect(status().isOk());
        putInterests(user, interestIds().subList(0, 3)).andExpect(status().isOk());
        putPreferences(user, 21, 40)
                .andExpect(jsonPath("$.data.completion.photos").value(false))
                .andExpect(jsonPath("$.data.completion.complete").value(false));

        String body = uploadPhoto(user, TestImages.png(400, 400)).andReturn().getResponse().getContentAsString();
        String photoId = JsonPath.read(body, "$.data[0].id");
        mvc.perform(get("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(jsonPath("$.data.completion.complete").value(true))
                .andExpect(jsonPath("$.data.completion.completedAt").exists());

        // Removing the only photo makes the profile incomplete again.
        mvc.perform(delete("/api/v1/me/photos/" + photoId).header(HttpHeaders.AUTHORIZATION, user.bearer()));
        mvc.perform(get("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(jsonPath("$.data.completion.complete").value(false))
                .andExpect(jsonPath("$.data.completion.completedAt").doesNotExist());
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions putBasics(Session s, LocalDate birthDate) throws Exception {
        return mvc.perform(put("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"displayName": "  Asha ", "birthDate": "%s", "gender": "WOMAN",
                         "bio": "Coffee and long walks.", "education": "  ", "relationshipGoal": "LONG_TERM"}"""
                        .formatted(birthDate)));
    }

    private ResultActions putLocation(Session s) throws Exception {
        return mvc.perform(put("/api/v1/me/location").header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\": 13.082712, \"longitude\": 80.270718, \"city\": \"Chennai\"}"));
    }

    private ResultActions putInterests(Session s, List<Integer> ids) throws Exception {
        return mvc.perform(put("/api/v1/me/interests").header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"interestIds\": " + ids + "}"));
    }

    private ResultActions putPreferences(Session s, int minAge, int maxAge) throws Exception {
        return mvc.perform(put("/api/v1/me/preferences").header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"minAge": %d, "maxAge": %d, "maxDistanceKm": 25,
                         "interestedIn": ["MAN"], "relationshipGoals": ["LONG_TERM"]}""".formatted(minAge, maxAge)));
    }

    private ResultActions uploadPhoto(Session s, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/v1/me/photos")
                .file(new MockMultipartFile("file", "photo", "image/jpeg", bytes))
                .header(HttpHeaders.AUTHORIZATION, s.bearer()));
    }

    private List<Integer> interestIds() throws Exception {
        String body = mvc.perform(get("/api/v1/interests").header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data[*].id");
    }
}
