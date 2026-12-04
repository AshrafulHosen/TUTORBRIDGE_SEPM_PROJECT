package com.tutorbridge.matching.strategy;

import com.tutorbridge.catalog.Area;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.TutorProfile;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Scores whether the post's neighbourhood is among the tutor's preferred teaching areas.
 */
@Component
@Order(2)
public class LocationScoreStrategy implements ScoreStrategy {

    private final double weight;

    public LocationScoreStrategy(@Value("${matching.weights.location:0.3}") double weight) {
        this.weight = weight;
    }

    @Override
    public double score(TuitionPost post, TutorProfile tutor) {
        return matchesArea(post.getArea(), tutor.getPreferredAreas()) ? 1.0 : 0.0;
    }

    @Override
    public double weight() {
        return weight;
    }

    @Override
    public String explain(TuitionPost post, TutorProfile tutor) {
        return matchesArea(post.getArea(), tutor.getPreferredAreas()) ? "Same area" : "Different area";
    }

    private static boolean matchesArea(Area postArea, Set<Area> preferredAreas) {
        if (postArea == null || preferredAreas == null || preferredAreas.isEmpty()) {
            return false;
        }
        for (Area area : preferredAreas) {
            if (area.getName().equalsIgnoreCase(postArea.getName())) {
                return true;
            }
        }
        return false;
    }
}
