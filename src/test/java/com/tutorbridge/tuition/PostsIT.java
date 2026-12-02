package com.tutorbridge.tuition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.tutorbridge.user.dto.ProfileDtos.UpdateTutorProfileRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;

class PostsIT extends com.tutorbridge.support.IntegrationTest {

    @Test
    void guardianPostsAtFormattedSalaryAndTutorSeesScoreNinetyWithBreakdown() throws Exception {
        String tutorToken = tutor();
        call(HttpMethod.PUT, "/api/tutors/me/profile", tutorToken, new UpdateTutorProfileRequest(
                null,
                null,
                "KUET",
                "Math and physics specialist",
                List.of("Mathematics", "Physics"),
                List.of("Class 9"),
                List.of("Bangla"),
                List.of("Sonadanga"),
                5000,
                8000))
                .andExpect(status().isOk());

        String guardianToken = guardian();
        MvcResult createResult = call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "Class 9 Math & Physics",
                "subjects", List.of("Mathematics", "Physics"),
                "area", "Sonadanga",
                "classLevel", "Class 9",
                "medium", "Bangla",
                "salary", "৳4,250",
                "daysPerWeek", 4,
                "description", "Evening slot"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.matchedTutorCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andReturn();

        long postId = json(createResult).get("post").get("id").asLong();

        MvcResult recResult = call(HttpMethod.GET, "/api/posts/recommended", tutorToken, null)
                .andExpect(status().isOk())
                .andReturn();

        JsonNode recommendations = json(recResult);
        JsonNode matched = null;
        for (JsonNode item : recommendations) {
            if (item.get("post").get("id").asLong() == postId) {
                matched = item;
                break;
            }
        }
        assertThat(matched).isNotNull();
        assertThat(matched.get("score").asInt()).isEqualTo(90);
        assertThat(matched.get("breakdown"))
                .extracting(part -> part.get("reason").asText())
                .containsExactly("2/2 subjects", "Same area", "Below expected salary");
    }

    @Test
    void tutorCannotCreatePost() throws Exception {
        String tutorToken = tutor();
        call(HttpMethod.POST, "/api/posts", tutorToken, Map.of(
                "title", "Not Allowed",
                "subjects", List.of("Mathematics"),
                "area", "Sonadanga",
                "classLevel", "Class 9",
                "medium", "Bangla",
                "salary", 5000,
                "daysPerWeek", 3))
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherGuardianGets404OnGetUpdateCloseAndDelete() throws Exception {
        String ownerToken = guardian();
        String otherToken = guardian();

        MvcResult created = call(HttpMethod.POST, "/api/posts", ownerToken, Map.of(
                "title", "Owner Post",
                "subjects", List.of("Chemistry"),
                "area", "Boyra",
                "classLevel", "Class 10",
                "medium", "Bangla",
                "salary", 6000,
                "daysPerWeek", 4))
                .andExpect(status().isCreated())
                .andReturn();
        long postId = json(created).get("post").get("id").asLong();

        call(HttpMethod.GET, "/api/posts/" + postId, otherToken, null).andExpect(status().isNotFound());
        call(HttpMethod.PUT, "/api/posts/" + postId, otherToken, Map.of(
                "title", "Hijack",
                "subjects", List.of("Chemistry"),
                "area", "Boyra",
                "classLevel", "Class 10",
                "medium", "Bangla",
                "salary", 6000,
                "daysPerWeek", 4))
                .andExpect(status().isNotFound());
        call(HttpMethod.PATCH, "/api/posts/" + postId + "/close", otherToken, null).andExpect(status().isNotFound());
        call(HttpMethod.DELETE, "/api/posts/" + postId, otherToken, null).andExpect(status().isNotFound());
    }

    @Test
    void browseSupportsFiltersAndPagination() throws Exception {
        String guardianToken = guardian();
        String tutorToken = tutor();

        call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "ICT in Nirala",
                "subjects", List.of("ICT"),
                "area", "Nirala",
                "classLevel", "HSC",
                "medium", "English",
                "salary", 7500,
                "daysPerWeek", 3))
                .andExpect(status().isCreated());

        call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "Science in Daulatpur",
                "subjects", List.of("Science"),
                "area", "Daulatpur",
                "classLevel", "Class 7",
                "medium", "Bangla",
                "salary", 3500,
                "daysPerWeek", 4))
                .andExpect(status().isCreated());

        call(HttpMethod.GET, "/api/posts?subject=ICT&area=Nirala&minSalary=7000&page=0&size=5", tutorToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("ICT in Nirala"))
                .andExpect(jsonPath("$.content[0].area").value("Nirala"));
    }

    @Test
    void invalidPostPayloadReturnsReadableValidationErrors() throws Exception {
        String guardianToken = guardian();

        call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "",
                "subjects", List.of("Mathematics"),
                "area", "Sonadanga",
                "classLevel", "Class 9",
                "medium", "Bangla",
                "salary", 5000,
                "daysPerWeek", 9))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").exists())
                .andExpect(jsonPath("$.errors.daysPerWeek").exists());

        call(HttpMethod.POST, "/api/posts", guardianToken, Map.of(
                "title", "Bad Salary",
                "subjects", List.of("Mathematics"),
                "area", "Sonadanga",
                "classLevel", "Class 9",
                "medium", "Bangla",
                "salary", "abc",
                "daysPerWeek", 4))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Enter an amount in taka, like 5000."));
    }
}
