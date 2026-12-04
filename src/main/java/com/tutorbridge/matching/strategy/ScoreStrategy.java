package com.tutorbridge.matching.strategy;

import com.tutorbridge.tuition.TuitionPost;
import com.tutorbridge.user.TutorProfile;

/**
 * Scoring strategy evaluating one compatibility dimension between a tuition post and a tutor.
 *
 * <p><strong>Why this pattern (Strategy):</strong> Matching criteria (subject overlap, location
 * proximity, and salary alignment) evolve independently and carry configurable weights. Encapsulating
 * each criterion behind {@code ScoreStrategy} lets {@code MatchingService} aggregate any ordered
 * list of Spring-injected strategies without conditional branching, making new criteria trivial to
 * add and each rule independently unit-testable.
 */
public interface ScoreStrategy {

    /** Returns a normalized compatibility score in {@code [0.0, 1.0]}. */
    double score(TuitionPost post, TutorProfile tutor);

    /** Returns the configured weight for this criterion (all strategy weights must sum to 1.0). */
    double weight();

    /** Returns a concise human-readable explanation of how this criterion scored. */
    String explain(TuitionPost post, TutorProfile tutor);

    default String criterion() {
        return getClass().getSimpleName();
    }
}
