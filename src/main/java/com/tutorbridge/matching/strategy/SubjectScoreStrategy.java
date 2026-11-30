package com.tutorbridge.matching.strategy;

import com.tutorbridge.catalog.Subject;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.TutorProfile;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Scores how many of the post's requested subjects the tutor teaches.
 */
@Component
@Order(1)
public class SubjectScoreStrategy implements ScoreStrategy {

    private final double weight;

    public SubjectScoreStrategy(@Value("${matching.weights.subject:0.5}") double weight) {
        this.weight = weight;
    }

    @Override
    public double score(TuitionPost post, TutorProfile tutor) {
        Set<Subject> postSubjects = post.getSubjects();
        if (postSubjects == null || postSubjects.isEmpty()) {
            return 0.0;
        }
        int overlap = countOverlap(postSubjects, tutor.getSubjects());
        return (double) overlap / postSubjects.size();
    }

    @Override
    public double weight() {
        return weight;
    }

    @Override
    public String explain(TuitionPost post, TutorProfile tutor) {
        Set<Subject> postSubjects = post.getSubjects();
        int total = postSubjects == null ? 0 : postSubjects.size();
        int overlap = total == 0 ? 0 : countOverlap(postSubjects, tutor.getSubjects());
        return overlap + "/" + total + " subjects";
    }

    private static int countOverlap(Set<Subject> postSubjects, Set<Subject> tutorSubjects) {
        if (tutorSubjects == null || tutorSubjects.isEmpty()) {
            return 0;
        }
        Set<String> tutorNames = tutorSubjects.stream()
                .map(s -> s.getName().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        int count = 0;
        for (Subject subject : postSubjects) {
            if (tutorNames.contains(subject.getName().toLowerCase(Locale.ROOT))) {
                count++;
            }
        }
        return count;
    }
}
