package com.fraudlens.rules;

import com.fraudlens.alert.AlertSeverity;

public record RuleHit(
        String ruleCode,
        String ruleName,
        RuleCategory category,
        AlertSeverity severity,
        int pointsAdded,
        String evidence,
        String explanation
) {
}
