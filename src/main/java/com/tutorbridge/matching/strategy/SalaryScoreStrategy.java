package com.tutorbridge.matching.strategy;

import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.TutorProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Scores salary compatibility with linear decay down to zero at 30% below the tutor's minimum.
 */
@Component
@Order(3)
public class SalaryScoreStrategy implements ScoreStrategy {

    public static final double DECAY_RANGE = 0.30;

    private final double weight;

    public SalaryScoreStrategy(@Value("${matching.weights.salary:0.2}") double weight) {
        this.weight = weight;
    }

    @Override
    public double score(TuitionPost post, TutorProfile tutor) {
        Integer min = tutor.getSalaryMin();
        if (min == null || min <= 0) {
            return 1.0;
        }
        if (post.getSalary() >= min) {
            return 1.0;
        }
        double shortfallRatio = (double) (min - post.getSalary()) / (min * DECAY_RANGE);
        return Math.max(0.0, Math.min(1.0, 1.0 - shortfallRatio));
    }

    @Override
    public double weight() {
        return weight;
    }

    @Override
    public String explain(TuitionPost post, TutorProfile tutor) {
        Integer min = tutor.getSalaryMin();
        if (min == null || min <= 0 || post.getSalary() >= min) {
            return "Meets expected salary";
        }
        return score(post, tutor) > 0.0 ? "Below expected salary" : "Too far below expected salary";
    }
}
