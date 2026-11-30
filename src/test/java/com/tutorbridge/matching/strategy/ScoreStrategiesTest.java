package com.tutorbridge.matching.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.tutorbridge.catalog.Area;
import com.tutorbridge.catalog.Subject;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.TutorProfile;
import com.tutorbridge.user.User;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScoreStrategiesTest {

    private final SubjectScoreStrategy subjectStrategy = new SubjectScoreStrategy(0.5);
    private final LocationScoreStrategy locationStrategy = new LocationScoreStrategy(0.3);
    private final SalaryScoreStrategy salaryStrategy = new SalaryScoreStrategy(0.2);

    @Test
    void subjectStrategyHandlesNoPartialAndFullOverlap() {
        Subject math = new Subject("Mathematics");
        Subject physics = new Subject("Physics");
        Subject chemistry = new Subject("Chemistry");
        TuitionPost post = post(Set.of(math, physics), "Sonadanga", 5000);
        TutorProfile tutor = tutor(Set.of(chemistry), "Sonadanga", 5000);

        assertThat(subjectStrategy.score(post, tutor)).isEqualTo(0.0);
        assertThat(subjectStrategy.explain(post, tutor)).isEqualTo("0/2 subjects");

        tutor.setSubjects(Set.of(math, chemistry));
        assertThat(subjectStrategy.score(post, tutor)).isCloseTo(0.5, within(1e-6));
        assertThat(subjectStrategy.explain(post, tutor)).isEqualTo("1/2 subjects");

        tutor.setSubjects(Set.of(math, physics));
        assertThat(subjectStrategy.score(post, tutor)).isCloseTo(1.0, within(1e-6));
        assertThat(subjectStrategy.explain(post, tutor)).isEqualTo("2/2 subjects");
    }

    @Test
    void locationStrategyMatchesPreferredAreas() {
        TuitionPost post = post(Set.of(new Subject("Mathematics")), "Sonadanga", 5000);
        TutorProfile tutor = tutor(Set.of(new Subject("Mathematics")), "Boyra", 5000);

        assertThat(locationStrategy.score(post, tutor)).isEqualTo(0.0);
        assertThat(locationStrategy.explain(post, tutor)).isEqualTo("Different area");

        tutor.setPreferredAreas(Set.of(new Area("Sonadanga"), new Area("Nirala")));
        assertThat(locationStrategy.score(post, tutor)).isEqualTo(1.0);
        assertThat(locationStrategy.explain(post, tutor)).isEqualTo("Same area");
    }

    @Test
    void salaryStrategyHandlesExactBoundaryDecayAndNoMinimum() {
        Subject math = new Subject("Mathematics");
        TutorProfile tutor = tutor(Set.of(math), "Sonadanga", 10000);

        // Exact boundary (10000 == 10000)
        assertThat(salaryStrategy.score(post(Set.of(math), "Sonadanga", 10000), tutor)).isEqualTo(1.0);
        assertThat(salaryStrategy.explain(post(Set.of(math), "Sonadanga", 10000), tutor))
                .isEqualTo("Meets expected salary");

        // 15% below (8500 vs 10000) -> 0.5
        TuitionPost fifteenBelow = post(Set.of(math), "Sonadanga", 8500);
        assertThat(salaryStrategy.score(fifteenBelow, tutor)).isCloseTo(0.5, within(1e-6));
        assertThat(salaryStrategy.explain(fifteenBelow, tutor)).isEqualTo("Below expected salary");

        // Exactly 30% below (7000 vs 10000) -> 0.0
        TuitionPost thirtyBelow = post(Set.of(math), "Sonadanga", 7000);
        assertThat(salaryStrategy.score(thirtyBelow, tutor)).isCloseTo(0.0, within(1e-6));
        assertThat(salaryStrategy.explain(thirtyBelow, tutor)).isEqualTo("Too far below expected salary");

        // Beyond 30% below (5000 vs 10000) -> clamped to 0.0
        assertThat(salaryStrategy.score(post(Set.of(math), "Sonadanga", 5000), tutor)).isEqualTo(0.0);

        // No minimum configured -> 1.0
        tutor.setSalaryMin(null);
        assertThat(salaryStrategy.score(post(Set.of(math), "Sonadanga", 3000), tutor)).isEqualTo(1.0);
    }

    private static TuitionPost post(Set<Subject> subjects, String areaName, int salary) {
        User guardian = new User("Guardian", "g@example.com", "hash", "01711000001", Role.GUARDIAN);
        return new TuitionPost(
                guardian,
                new Area(areaName),
                subjects,
                "Test Post",
                "Class 9",
                "Bangla",
                salary,
                4,
                "Desc");
    }

    private static TutorProfile tutor(Set<Subject> subjects, String areaName, Integer salaryMin) {
        User tutorUser = new User("Tutor", "t@example.com", "hash", "01711000002", Role.TUTOR);
        TutorProfile profile = new TutorProfile(tutorUser);
        profile.setSubjects(subjects);
        profile.setPreferredAreas(Set.of(new Area(areaName)));
        profile.setClassLevels(Set.of("Class 9"));
        profile.setMediums(Set.of("Bangla"));
        profile.setSalaryMin(salaryMin);
        profile.setSalaryMax(15000);
        return profile;
    }
}
