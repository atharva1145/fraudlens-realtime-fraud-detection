package com.fraudlens.scoring;

public record ScoreContribution(
        String factor,
        String category,
        int points,
        int maxPoints,
        String observedValue,
        String baselineValue,
        String explanation
) {
}
