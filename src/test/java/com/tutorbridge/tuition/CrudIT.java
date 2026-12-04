package com.tutorbridge.tuition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.user.dto.ProfileDtos.UpdateTutorProfileRequest;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

class CrudIT extends com.tutorbridge.support.IntegrationTest {

    @Autowired
    private TuitionPostRepository tuitionPostRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void postCrudLifecycleCreateReadUpdateCloseAndDelete() throws Exception {
        String guardianToken = guardian();

        MvcResult created = call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "Class 8 English",
                "subjects", List.of("English"),
                "area", "Gollamari",
                "classLevel", "Class 8",
                "medium", "English",
                "salary", 5500,
                "daysPerWeek", 3,
                "description", "Initial description"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andReturn();
        long postId = json(created).get("post").get("id").asLong();

        call(HttpMethod.GET, "/api/posts/" + postId, guardianToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Class 8 English"));

        call(HttpMethod.GET, "/api/posts/mine", guardianToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].post.id").value(postId))
                .andExpect(jsonPath("$[0].totalApplicants").value(0));

        call(HttpMethod.PUT, "/api/posts/" + postId, guardianToken, Map.of(
                "title", "Class 8 English & Math",
                "subjects", List.of("English", "Mathematics"),
                "area", "Gollamari",
                "classLevel", "Class 8",
                "medium", "English",
                "salary", 6500,
                "daysPerWeek", 4,
                "description", "Updated description"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Class 8 English & Math"))
                .andExpect(jsonPath("$.salary").value(6500));

        call(HttpMethod.PATCH, "/api/posts/" + postId + "/close", guardianToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        call(HttpMethod.DELETE, "/api/posts/" + postId, guardianToken, null)
                .andExpect(status().isNoContent());

        call(HttpMethod.GET, "/api/posts/" + postId, guardianToken, null)
                .andExpect(status().isNotFound());
    }

    @Test
    void deletingPostWithApplicationsReturnsConflict() throws Exception {
        String guardianToken = guardian();
        String tutorToken = tutor();

        MvcResult created = call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "Post With Applicant",
                "subjects", List.of("Mathematics"),
                "area", "Fulbarigate",
                "classLevel", "SSC",
                "medium", "Bangla",
                "salary", 6000,
                "daysPerWeek", 4))
                .andExpect(status().isCreated())
                .andReturn();
        long postId = json(created).get("post").get("id").asLong();

        MvcResult meResult = call(HttpMethod.GET, "/api/auth/me", tutorToken, null)
                .andExpect(status().isOk())
                .andReturn();
        long tutorId = json(meResult).get("id").asLong();

        TuitionPost post = tuitionPostRepository.findById(postId).orElseThrow();
        User tutorUser = userRepository.findById(tutorId).orElseThrow();
        applicationRepository.save(new Application(post, tutorUser, "Interested", 80));

        call(HttpMethod.DELETE, "/api/posts/" + postId, guardianToken, null)
                .andExpect(status().isConflict());
    }

    @Test
    void demoCrudLifecycleHasParticipantOnlyPhonesAndReturnsApplicationToShortlisted() throws Exception {
        Flow flow = shortlistedFlow();
        String time = Instant.now().plusSeconds(172_800).toString();
        MvcResult created = call(HttpMethod.POST, "/api/applications/" + flow.applicationId() + "/demo",
                flow.guardianToken(), demoBody(time))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.postTitle").value("Day 3 Math Tuition"))
                .andExpect(jsonPath("$.guardianPhone").isNotEmpty())
                .andExpect(jsonPath("$.tutorPhone").isNotEmpty())
                .andReturn();
        long demoId = json(created).get("id").asLong();

        call(HttpMethod.GET, "/api/demos/" + demoId, flow.tutorToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postArea").value("Sonadanga"));
        call(HttpMethod.GET, "/api/demos/mine", flow.guardianToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(demoId));
        call(HttpMethod.GET, "/api/demos/mine", flow.tutorToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(demoId));

        String later = Instant.now().plusSeconds(259_200).toString();
        call(HttpMethod.PUT, "/api/demos/" + demoId, flow.guardianToken(), demoBody(later))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduledAt").value(later));

        call(HttpMethod.DELETE, "/api/demos/" + demoId, flow.guardianToken(), null)
                .andExpect(status().isNoContent());
        call(HttpMethod.GET, "/api/demos/" + demoId, flow.guardianToken(), null)
                .andExpect(status().isNotFound());
        assertThat(applicationRepository.findById(flow.applicationId()).orElseThrow().getStatus().name())
                .isEqualTo("SHORTLISTED");
    }

    @Test
    void demoValidationDuplicateAndNonParticipantAccessAreEnforced() throws Exception {
        Flow flow = shortlistedFlow();
        String otherGuardian = guardian();
        String otherTutor = tutor();
        String future = Instant.now().plusSeconds(172_800).toString();
        String path = "/api/applications/" + flow.applicationId() + "/demo";

        call(HttpMethod.POST, path, flow.guardianToken(), demoBody(Instant.now().minusSeconds(60).toString()))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, path, otherGuardian, demoBody(future))
                .andExpect(status().isNotFound());
        call(HttpMethod.POST, path, flow.tutorToken(), demoBody(future))
                .andExpect(status().isForbidden());
        call(HttpMethod.POST, path, null, demoBody(future))
                .andExpect(status().isUnauthorized());
        MvcResult created = call(HttpMethod.POST, path, flow.guardianToken(), demoBody(future))
                .andExpect(status().isCreated()).andReturn();
        long demoId = json(created).get("id").asLong();

        call(HttpMethod.POST, path, flow.guardianToken(), demoBody(future))
                .andExpect(status().isConflict());
        call(HttpMethod.GET, "/api/demos/" + demoId, otherGuardian, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.GET, "/api/demos/" + demoId, otherTutor, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.GET, "/api/demos/mine", otherTutor, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        call(HttpMethod.PUT, "/api/demos/" + demoId, otherGuardian, demoBody(future))
                .andExpect(status().isNotFound());
        call(HttpMethod.DELETE, "/api/demos/" + demoId, otherGuardian, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.PUT, "/api/demos/" + demoId, flow.tutorToken(), demoBody(future))
                .andExpect(status().isForbidden());
    }

    @Test
    void applyShortlistDemoAcceptReviewCrudUpdatesRatingsAndOwnerPostDetails() throws Exception {
        Flow flow = shortlistedFlow();
        call(HttpMethod.POST, "/api/posts/" + flow.postId() + "/review", flow.guardianToken(), reviewBody(5))
                .andExpect(status().isConflict());
        call(HttpMethod.POST, "/api/applications/" + flow.applicationId() + "/accept",
                flow.guardianToken(), null).andExpect(status().isConflict());

        String future = Instant.now().plusSeconds(172_800).toString();
        MvcResult demo = call(HttpMethod.POST, "/api/applications/" + flow.applicationId() + "/demo",
                flow.guardianToken(), demoBody(future)).andExpect(status().isCreated()).andReturn();
        long demoId = json(demo).get("id").asLong();
        call(HttpMethod.POST, "/api/applications/" + flow.applicationId() + "/accept",
                flow.guardianToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        call(HttpMethod.PUT, "/api/demos/" + demoId, flow.guardianToken(), demoBody(future))
                .andExpect(status().isConflict());

        call(HttpMethod.GET, "/api/posts/" + flow.postId(), flow.guardianToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewed").value(false))
                .andExpect(jsonPath("$.acceptedApplicationId").value(flow.applicationId()))
                .andExpect(jsonPath("$.acceptedTutorName").isNotEmpty());

        MvcResult review = call(HttpMethod.POST, "/api/posts/" + flow.postId() + "/review",
                flow.guardianToken(), reviewBody(5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tutorId").value(flow.tutorId()))
                .andReturn();
        long reviewId = json(review).get("id").asLong();
        call(HttpMethod.POST, "/api/posts/" + flow.postId() + "/review", flow.guardianToken(), reviewBody(4))
                .andExpect(status().isConflict());
        call(HttpMethod.GET, "/api/posts/" + flow.postId(), flow.guardianToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewed").value(true));
        call(HttpMethod.GET, "/api/tutors/" + flow.tutorId() + "/reviews", flow.tutorToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(reviewId));
        assertRating(flow.tutorToken(), 5.0, 1);

        call(HttpMethod.PUT, "/api/reviews/" + reviewId, flow.guardianToken(), reviewBody(3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rating").value(3));
        assertRating(flow.tutorToken(), 3.0, 1);

        call(HttpMethod.DELETE, "/api/reviews/" + reviewId, flow.guardianToken(), null)
                .andExpect(status().isNoContent());
        assertRating(flow.tutorToken(), 0.0, 0);
        call(HttpMethod.GET, "/api/posts/" + flow.postId(), flow.guardianToken(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewed").value(false));
    }

    @Test
    void reviewValidationAuthorAdminAndRoleRulesAreEnforced() throws Exception {
        Flow flow = acceptedFlow();
        String otherGuardian = guardian();
        String reviewPath = "/api/posts/" + flow.postId() + "/review";

        call(HttpMethod.POST, reviewPath, flow.guardianToken(), reviewBody(6))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, reviewPath, flow.guardianToken(), Map.of(
                "rating", 4, "comment", "x".repeat(501)))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, reviewPath, otherGuardian, reviewBody(5))
                .andExpect(status().isNotFound());
        call(HttpMethod.POST, reviewPath, flow.tutorToken(), reviewBody(5))
                .andExpect(status().isForbidden());
        call(HttpMethod.POST, reviewPath, null, reviewBody(5))
                .andExpect(status().isUnauthorized());

        MvcResult review = call(HttpMethod.POST, reviewPath, flow.guardianToken(), reviewBody(4))
                .andExpect(status().isCreated()).andReturn();
        long id = json(review).get("id").asLong();
        call(HttpMethod.PUT, "/api/reviews/" + id, otherGuardian, reviewBody(2))
                .andExpect(status().isNotFound());
        call(HttpMethod.DELETE, "/api/reviews/" + id, otherGuardian, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.PUT, "/api/reviews/" + id, flow.tutorToken(), reviewBody(2))
                .andExpect(status().isForbidden());
        call(HttpMethod.DELETE, "/api/reviews/" + id, adminToken(), null)
                .andExpect(status().isNoContent());
        assertRating(flow.tutorToken(), 0.0, 0);
    }

    private Flow acceptedFlow() throws Exception {
        Flow flow = shortlistedFlow();
        call(HttpMethod.POST, "/api/applications/" + flow.applicationId() + "/demo",
                flow.guardianToken(), demoBody(Instant.now().plusSeconds(172_800).toString()))
                .andExpect(status().isCreated());
        call(HttpMethod.POST, "/api/applications/" + flow.applicationId() + "/accept",
                flow.guardianToken(), null).andExpect(status().isOk());
        return flow;
    }

    private Flow shortlistedFlow() throws Exception {
        String guardianToken = guardian();
        String tutorToken = tutor();
        call(HttpMethod.PUT, "/api/tutors/me/profile", tutorToken, new UpdateTutorProfileRequest(
                null, null, "KUET", null, List.of("Mathematics"), List.of("Class 9"),
                List.of("Bangla"), List.of("Sonadanga"), 4000, 7000))
                .andExpect(status().isOk());
        long tutorId = json(call(HttpMethod.GET, "/api/auth/me", tutorToken, null)
                .andExpect(status().isOk()).andReturn()).get("id").asLong();
        MvcResult post = call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "Day 3 Math Tuition", "subjects", List.of("Mathematics"),
                "area", "Sonadanga", "classLevel", "Class 9", "medium", "Bangla",
                "salary", 5000, "daysPerWeek", 4))
                .andExpect(status().isCreated()).andReturn();
        long postId = json(post).get("post").get("id").asLong();
        MvcResult applied = call(HttpMethod.POST, "/api/posts/" + postId + "/applications",
                tutorToken, Map.of("coverNote", "Ready to teach"))
                .andExpect(status().isCreated()).andReturn();
        long applicationId = json(applied).get("id").asLong();
        call(HttpMethod.POST, "/api/applications/" + applicationId + "/shortlist", guardianToken, null)
                .andExpect(status().isOk());
        return new Flow(guardianToken, tutorToken, postId, applicationId, tutorId);
    }

    private void assertRating(String tutorToken, double average, int count) throws Exception {
        call(HttpMethod.GET, "/api/tutors/me/profile", tutorToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ratingAvg").value(average))
                .andExpect(jsonPath("$.ratingCount").value(count));
    }

    private static Map<String, Object> demoBody(String at) {
        return Map.of("scheduledAt", at, "mode", "ONLINE", "location", "Meet link");
    }

    private static Map<String, Object> reviewBody(int rating) {
        return Map.of("rating", rating, "comment", "Helpful tutor");
    }

    private record Flow(String guardianToken, String tutorToken, long postId, long applicationId, long tutorId) {
    }
}
