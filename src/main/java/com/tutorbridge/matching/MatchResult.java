package com.tutorbridge.matching;

import java.util.List;

/**
 * Aggregated matching evaluation result for a tutor and tuition post pair.
 */
public record MatchResult(
        int score,
        boolean eligible,
        List<MatchPart> breakdown,
        List<String> filterReasons) {

    public MatchResult {
        breakdown = breakdown == null ? List.of() : List.copyOf(breakdown);
        filterReasons = filterReasons == null ? List.of() : List.copyOf(filterReasons);
    }

    public static MatchResult ineligible(List<String> filterReasons) {
        return new MatchResult(0, false, List.of(), filterReasons);
    }
}
