package com.fraudlens.scoring;

import com.fraudlens.rules.RuleHit;
import com.fraudlens.transaction.MonitoringVerdict;
import com.fraudlens.transaction.RiskLevel;
import java.util.List;

public record RiskAssessment(
        int riskScore,
        RiskLevel riskLevel,
        MonitoringVerdict verdict,
        boolean flagged,
        double mlFraudProbability,
        List<RuleHit> ruleHits,
        List<RuleHit> shadowHits,
        List<ScoreContribution> contributions,
        String summaryExplanation
) {
}
