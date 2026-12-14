package com.fraudlens.transaction;

import com.fraudlens.rules.RuleHit;
import com.fraudlens.scoring.ScoreContribution;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record TransactionEvaluationResponse(
        String transactionId,
        String sourceAccount,
        String destinationAccount,
        TransactionType type,
        Channel channel,
        BigDecimal amount,
        String currency,
        Instant timestamp,
        int riskScore,
        RiskLevel riskLevel,
        MonitoringVerdict verdict,
        boolean flagged,
        double mlFraudProbability,
        String alertId,
        String caseId,
        List<RuleHit> triggeredRules,
        List<RuleHit> shadowRules,
        List<ScoreContribution> scoreContributions,
        String summaryExplanation,
        long processingTimeMs,
        String monitoringMode,
        boolean actualBankingAuthorization,
        String disclaimer
) {
}
