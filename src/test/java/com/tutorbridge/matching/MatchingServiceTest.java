package com.tutorbridge.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.matching.strategy.LocationScoreStrategy;
import com.tutorbridge.matching.strategy.SalaryScoreStrategy;
import com.tutorbridge.matching.strategy.ScoreStrategy;
import com.tutorbridge.matching.strategy.SubjectScoreStrategy;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.User;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MatchingServiceTest {

    @Test
    void constructorRequiresWeightsToSumToOne() {
        ScoreStrategy first = mock(ScoreStrategy.class);
        ScoreStrategy second = mock(ScoreStrategy.class);
        when(first.weight()).thenReturn(0.5);
        when(second.weight()).thenReturn(0.4);

        assertThatThrownBy(() -> new MatchingService(List.of(first, second)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sum to 1.0");
    }

    @Test
    void hardFiltersSkipStrategiesAndReturnFilterReasons() {
        ScoreStrategy strategy = mock(ScoreStrategy.class);
        when(strategy.weight()).thenReturn(1.0);
        MatchingService service = new MatchingService(List.of(strategy));

        TuitionPost post = createPost(Set.of(new Subject("Mathematics")), "Sonadanga", "Class 8", "English", 5000);
        TutorProfile tutor = createTutor(Set.of(new Subject("Mathematics")), "Sonadanga", Set.of("Class 9"), Set.of("Bangla"), 5000);

        MatchResult result = service.evaluate(post, tutor);

        assertThat(result.eligible()).isFalse();
        assertThat(result.score()).isZero();
        assertThat(result.filterReasons())
                .containsExactly("Doesn't teach Class 8", "Doesn't teach English medium");
        verify(strategy, never()).score(any(), any());
        verify(strategy, never()).explain(any(), any());
    }

    @Test
    void mockedStrategiesClampAndRoundWeightedScore() {
        ScoreStrategy s1 = mock(ScoreStrategy.class);
        ScoreStrategy s2 = mock(ScoreStrategy.class);
        when(s1.weight()).thenReturn(0.6);
        when(s2.weight()).thenReturn(0.4);
        when(s1.criterion()).thenReturn("S1");
        when(s2.criterion()).thenReturn("S2");

        TuitionPost post = createPost(Set.of(new Subject("Mathematics")), "Sonadanga", "Class 9", "Bangla", 5000);
        TutorProfile tutor = createTutor(Set.of(new Subject("Mathematics")), "Sonadanga", Set.of("Class 9"), Set.of("Bangla"), 5000);

        when(s1.score(post, tutor)).thenReturn(1.5); // clamped to 1.0
        when(s2.score(post, tutor)).thenReturn(-0.2); // clamped to 0.0
        when(s1.explain(post, tutor)).thenReturn("ok");
        when(s2.explain(post, tutor)).thenReturn("low");

        MatchingService service = new MatchingService(List.of(s1, s2));
        MatchResult result = service.evaluate(post, tutor);

        assertThat(result.eligible()).isTrue();
        assertThat(result.score()).isEqualTo(60);
        assertThat(result.breakdown()).hasSize(2);
    }

    @Test
    void realStrategiesComputeKnownScoreOfThirtyFive() {
        MatchingService service = new MatchingService(List.of(
                new SubjectScoreStrategy(0.5),
                new LocationScoreStrategy(0.3),
                new SalaryScoreStrategy(0.2)));

        Subject math = new Subject("Mathematics");
        Subject physics = new Subject("Physics");
        TuitionPost post = createPost(Set.of(math, physics), "Sonadanga", "Class 9", "Bangla", 4250);
        TutorProfile tutor = createTutor(Set.of(math), "Boyra", Set.of("Class 9"), Set.of("Bangla"), 5000);

        MatchResult result = service.evaluate(post, tutor);

        // 0.5 * (1/2) + 0.3 * 0 + 0.2 * 0.5 = 0.25 + 0 + 0.10 = 0.35 -> 35
        assertThat(result.eligible()).isTrue();
        assertThat(result.score()).isEqualTo(35);
        assertThat(result.breakdown())
                .extracting(MatchPart::reason)
                .containsExactly("1/2 subjects", "Different area", "Below expected salary");
    }

    private static TuitionPost createPost(
            Set<Subject> subjects, String area, String classLevel, String medium, int salary) {
        User guardian = new User("Guardian", "g@example.com", "hash", "01711000001", Role.GUARDIAN);
        return new TuitionPost(
                guardian,
                new Area(area),
                subjects,
                "Post",
                classLevel,
                medium,
                salary,
                4,
                "Desc");
    }

    private static TutorProfile createTutor(
            Set<Subject> subjects, String area, Set<String> classLevels, Set<String> mediums, int salaryMin) {
        User tutorUser = new User("Tutor", "t@example.com", "hash", "01711000002", Role.TUTOR);
        TutorProfile profile = new TutorProfile(tutorUser);
        profile.setSubjects(subjects);
        profile.setPreferredAreas(Set.of(new Area(area)));
        profile.setClassLevels(classLevels);
        profile.setMediums(mediums);
        profile.setSalaryMin(salaryMin);
        profile.setSalaryMax(10000);
        return profile;
    }
}
