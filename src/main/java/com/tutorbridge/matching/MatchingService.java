package com.tutorbridge.matching;

import com.tutorbridge.matching.strategy.ScoreStrategy;
import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.TutorProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Evaluates tutor-to-post compatibility by applying hard eligibility filters first, then
 * aggregating all configured {@link ScoreStrategy} implementations.
 */
@Service
public class MatchingService {

    private static final double WEIGHT_TOLERANCE = 0.001;

    private final List<ScoreStrategy> strategies;

    public MatchingService(List<ScoreStrategy> strategies) {
        if (strategies == null || strategies.isEmpty()) {
            throw new IllegalStateException("At least one ScoreStrategy is required.");
        }
        double totalWeight = strategies.stream().mapToDouble(ScoreStrategy::weight).sum();
        if (Math.abs(totalWeight - 1.0) > WEIGHT_TOLERANCE) {
            throw new IllegalStateException("Matching strategy weights must sum to 1.0, got " + totalWeight);
        }
        this.strategies = List.copyOf(strategies);
    }

    public MatchResult evaluate(TuitionPost post, TutorProfile tutor) {
        List<String> filterReasons = checkHardFilters(post, tutor);
        if (!filterReasons.isEmpty()) {
            return MatchResult.ineligible(filterReasons);
        }

        List<MatchPart> breakdown = new ArrayList<>(strategies.size());
        double weightedSum = 0.0;
        for (ScoreStrategy strategy : strategies) {
            double raw = clampUnit(strategy.score(post, tutor));
            double weight = strategy.weight();
            weightedSum += raw * weight;
            breakdown.add(new MatchPart(
                    strategy.criterion(),
                    raw,
                    weight,
                    strategy.explain(post, tutor)));
        }

        int finalScore = (int) Math.max(0, Math.min(100, Math.round(100.0 * weightedSum)));
        return new MatchResult(finalScore, true, breakdown, List.of());
    }

    private static List<String> checkHardFilters(TuitionPost post, TutorProfile tutor) {
        List<String> reasons = new ArrayList<>();
        if (!containsIgnoreCase(tutor.getClassLevels(), post.getClassLevel())) {
            reasons.add("Doesn't teach " + post.getClassLevel());
        }
        if (!containsIgnoreCase(tutor.getMediums(), post.getMedium())) {
            reasons.add("Doesn't teach " + post.getMedium() + " medium");
        }
        return reasons;
    }

    private static boolean containsIgnoreCase(Set<String> values, String target) {
        if (values == null || target == null) {
            return false;
        }
        for (String value : values) {
            if (value != null && value.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private static double clampUnit(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
