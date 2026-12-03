package com.tutorbridge.tuition;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tutorbridge.application.Application;
import com.tutorbridge.application.ApplicationRepository;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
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
}
