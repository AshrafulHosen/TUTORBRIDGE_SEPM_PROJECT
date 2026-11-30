package com.tutorbridge.matching;

/**
 * Individual criterion score, configured weight, and human-readable explanation.
 */
public record MatchPart(
        String criterion,
        double rawScore,
        double weight,
        String reason) {
}
