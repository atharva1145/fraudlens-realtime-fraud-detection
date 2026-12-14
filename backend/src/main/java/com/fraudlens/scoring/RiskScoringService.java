package com.fraudlens.scoring;

import com.fraudlens.config.FraudLensProperties;
import com.fraudlens.rules.RuleEvaluationContext;
import com.fraudlens.rules.RuleHit;
import com.fraudlens.scoring.MlScoringService.FeatureAttribution;
import com.fraudlens.scoring.MlScoringService.MlPrediction;
import com.fraudlens.transaction.MonitoringVerdict;
import com.fraudlens.transaction.RiskLevel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class RiskScoringService {

    private final FraudLensProperties properties;
    private final MlScoringService mlScoringService;

    public RiskScoringService(FraudLensProperties properties, MlScoringService mlScoringService) {
        this.properties = properties;
        this.mlScoringService = mlScoringService;
    }

    public RiskAssessment score(RuleEvaluationContext ctx, List<RuleHit> ruleHits) {
        return score(ctx, ruleHits, List.of());
    }

    public RiskAssessment score(RuleEvaluationContext ctx, List<RuleHit> ruleHits, List<RuleHit> shadowHits) {
        List<ScoreContribution> contributions = new ArrayList<>();
        int totalPoints = 0;

        // 1. Deterministic Rule Engine contributions
        for (RuleHit hit : ruleHits) {
            contributions.add(new ScoreContribution(
                    hit.ruleName() + " [" + hit.ruleCode() + "]",
                    "RULE_" + hit.category().name(),
                    hit.pointsAdded(),
                    hit.pointsAdded(),
                    hit.evidence(),
                    "Rule threshold",
                    hit.explanation()
            ));
            totalPoints += hit.pointsAdded();
        }

        // 2. Trained ML Ensemble Probability & Additive Feature Attributions
        MlPrediction mlPred = mlScoringService.predict(ctx);
        if (mlPred.probability() >= 0.45) {
            int mlPts = (int) Math.min(28, Math.round((mlPred.probability() - 0.35) * 42.0));
            if (mlPts > 0) {
                String topDrivers = mlPred.topDrivers().stream()
                        .limit(3)
                        .map(d -> d.featureName() + "(+" + String.format("%.2f", d.logOddsContribution()) + ")")
                        .collect(Collectors.joining(", "));
                contributions.add(new ScoreContribution(
                        "ML Classifier (" + mlPred.modelName() + ")",
                        "ML_ENSEMBLE",
                        mlPts,
                        28,
                        String.format("p=%.1f%% [%s]", mlPred.probability() * 100.0, topDrivers.isBlank() ? "joint features" : topDrivers),
                        "Calibrated p < 45%",
                        "Calibrated scikit-learn logistic model assigned "
                                + String.format("%.1f%%", mlPred.probability() * 100.0)
                                + " fraud probability based on joint feature attributions"
                ));
                totalPoints += mlPts;
            }
        }

        // 3. Statistical Z-Score Amount Deviation
        totalPoints += computeAmountZScorePoints(ctx, contributions);

        // 4. Compound ATO Synergy: New Device + Foreign Geo or Off-Hours
        totalPoints += computeCompoundSynergyPoints(ctx, contributions);

        // 5. PaySim Destination Zero-Balance / Round-Drain Behavioral Signal
        totalPoints += computePaySimBehavioralSignal(ctx, contributions);

        // 6. Card PCA Continuous Anomaly Signal
        totalPoints += computeContinuousPcaSignal(ctx, contributions);

        // 7. Coordinated Graph Ring Synergy (shared device/IP + mule fan-in)
        totalPoints += computeGraphRingSynergy(ctx, contributions);

        // 7. Account Risk Tier Baseline Adjustment
        int accountTierPoints = switch (ctx.account().getRiskTier()) {
            case HIGH_RISK -> 12;
            case ELEVATED -> 6;
            case STANDARD, LOW -> 0;
        };
        if (accountTierPoints > 0) {
            contributions.add(new ScoreContribution(
                    "Account Risk Tier Baseline",
                    "ACCOUNT_PROFILE",
                    accountTierPoints,
                    12,
                    ctx.account().getRiskTier().name(),
                    "STANDARD",
                    "Prior flagged history elevates baseline risk sensitivity for this account"
            ));
            totalPoints += accountTierPoints;
        }

        // Shadow rules are surfaced in explainability with 0 live score impact
        for (RuleHit sh : shadowHits) {
            contributions.add(new ScoreContribution(
                    "[SHADOW] " + sh.ruleName() + " [" + sh.ruleCode() + "]",
                    "SHADOW_" + sh.category().name(),
                    0,
                    sh.pointsAdded(),
                    sh.evidence(),
                    "Shadow evaluation only (0 live pts)",
                    "Shadow rule matched without impacting live score: " + sh.explanation()
            ));
        }

        int boundedScore = Math.max(0, Math.min(100, totalPoints));
        RiskLevel level = mapRiskLevel(boundedScore);
        MonitoringVerdict verdict = mapVerdict(boundedScore);
        boolean flagged = boundedScore >= properties.getScoring().getAlertThreshold();
        String summary = buildSummary(boundedScore, level, mlPred.probability(), contributions);

        return new RiskAssessment(
                boundedScore, level, verdict, flagged, mlPred.probability(),
                ruleHits, shadowHits, contributions, summary);
    }

    private int computeAmountZScorePoints(RuleEvaluationContext ctx, List<ScoreContribution> contributions) {
        BigDecimal avg = ctx.account().getAvgTransactionAmount();
        BigDecimal std = ctx.account().getStdDevAmount();
        if (avg == null || std == null) {
            return 0;
        }
        double effectiveStd = Math.max(std.doubleValue(), 35.0);
        double z = (ctx.amount().doubleValue() - avg.doubleValue()) / effectiveStd;
        if (z <= 1.75) {
            return 0;
        }
        int pts = (int) Math.min(20, Math.round((z - 1.5) * 4.0));
        if (pts > 0) {
            contributions.add(new ScoreContribution(
                    "Amount Behavioral Z-Score",
                    "STATISTICAL_PATTERN",
                    pts,
                    20,
                    String.format("z=%.2f ($%s)", z, ctx.amount().setScale(2, RoundingMode.HALF_UP)),
                    String.format("avg=$%s, std=$%.0f", avg.setScale(2, RoundingMode.HALF_UP), effectiveStd),
                    String.format("Amount is %.1f standard deviations above account's normal spending distribution", z)
            ));
        }
        return pts;
    }

    private int computeCompoundSynergyPoints(RuleEvaluationContext ctx, List<ScoreContribution> contributions) {
        Set<String> trustedDevices = ctx.trustedDeviceIds();
        boolean unknownDevice = ctx.deviceId() != null && !ctx.deviceId().isBlank()
                && !trustedDevices.isEmpty() && !trustedDevices.contains(ctx.deviceId());
        boolean foreignGeo = ctx.country() != null && !ctx.country().isBlank()
                && ctx.account().getTypicalCountry() != null
                && !ctx.account().getTypicalCountry().equalsIgnoreCase(ctx.country());
        int hourUtc = ctx.transactionTimestamp().atZone(ZoneOffset.UTC).getHour();
        boolean offHours = hourUtc >= 1 && hourUtc <= 5;

        Instant tenMinsAgo = ctx.transactionTimestamp().minus(Duration.ofMinutes(10));
        long recentBurst = ctx.recentTransactions().stream()
                .filter(t -> !t.getTimestamp().isBefore(tenMinsAgo))
                .count();

        int pts = 0;
        List<String> signals = new ArrayList<>();
        if (unknownDevice && foreignGeo) {
            pts += 14;
            signals.add("unseen device + cross-border location");
        }
        if (unknownDevice && recentBurst >= 2) {
            pts += 10;
            signals.add("unseen device + burst velocity (" + (recentBurst + 1) + " tx/10m)");
        }
        if (offHours && ctx.amount().doubleValue() >= 1000.0) {
            pts += 6;
            signals.add("off-hours high-value (" + hourUtc + ":00 UTC)");
        }

        if (pts > 0) {
            contributions.add(new ScoreContribution(
                    "Multi-Factor Behavioral Synergy",
                    "ATO_CORRELATION",
                    pts,
                    30,
                    String.join("; ", signals),
                    "Single-factor baseline",
                    "Compound risk amplification from correlated behavioral anomalies: " + String.join(", ", signals)
            ));
        }
        return pts;
    }

    private int computePaySimBehavioralSignal(RuleEvaluationContext ctx, List<ScoreContribution> contributions) {
        if (ctx.oldBalanceOrig() == null || ctx.oldBalanceDest() == null || ctx.newBalanceDest() == null) {
            return 0;
        }
        boolean isTransferOrCashOut = "TRANSFER".equalsIgnoreCase(ctx.type()) || "CASH_OUT".equalsIgnoreCase(ctx.type());
        if (!isTransferOrCashOut) {
            return 0;
        }
        boolean destWasZero = ctx.oldBalanceDest().compareTo(BigDecimal.ZERO) == 0;
        boolean exactOriginDrain = ctx.newBalanceOrig() != null
                && ctx.newBalanceOrig().compareTo(BigDecimal.ZERO) == 0
                && ctx.oldBalanceOrig().compareTo(BigDecimal.ZERO) > 0;
        boolean destUnchangedDespiteTransfer = "TRANSFER".equalsIgnoreCase(ctx.type())
                && ctx.newBalanceDest().compareTo(ctx.oldBalanceDest()) == 0
                && ctx.amount().doubleValue() > 1000.0;

        int pts = 0;
        if (exactOriginDrain && destWasZero && ctx.amount().doubleValue() >= 500.0) {
            pts = 18;
        } else if (destUnchangedDespiteTransfer) {
            pts = 15;
        }
        if (pts > 0) {
            contributions.add(new ScoreContribution(
                    "Mule / Ledger Flow Pattern",
                    "BALANCE_DYNAMICS",
                    pts,
                    18,
                    ctx.type() + " origNew=$" + (ctx.newBalanceOrig() != null ? ctx.newBalanceOrig() : "N/A")
                            + ", destOld=$" + ctx.oldBalanceDest(),
                    "Normal partial balance movement",
                    "Ledger flow matches synthetic mule-account transfer/cash-out pattern"
            ));
        }
        return pts;
    }

    private int computeGraphRingSynergy(RuleEvaluationContext ctx, List<ScoreContribution> contributions) {
        long sharedEndpoint = Math.max(ctx.distinctAccountsOnDevice(), ctx.distinctAccountsOnIp());
        if (sharedEndpoint >= 2 && ctx.distinctSendersToDestination() >= 2) {
            int pts = 16;
            contributions.add(new ScoreContribution(
                    "Coordinated Graph Ring Synergy",
                    "GRAPH_CORRELATION",
                    pts,
                    16,
                    (sharedEndpoint + 1) + " accounts on endpoint -> " + (ctx.distinctSendersToDestination() + 1) + " senders to target",
                    "Independent single-account flows",
                    "Multiple accounts sharing the same device/IP are simultaneously funneling funds into one collector account"
            ));
            return pts;
        }
        return 0;
    }

    private int computeContinuousPcaSignal(RuleEvaluationContext ctx, List<ScoreContribution> contributions) {
        if (ctx.pcaAnomalyScore() == null || ctx.pcaAnomalyScore() < 1.5) {
            return 0;
        }
        int pts = (int) Math.min(35, Math.round((ctx.pcaAnomalyScore() - 1.2) * 8.0));
        if (pts > 0) {
            contributions.add(new ScoreContribution(
                    "Card PCA Feature Divergence",
                    "CARD_PATTERN",
                    pts,
                    35,
                    String.format("PCA score %.2f", ctx.pcaAnomalyScore()),
                    "Normal PCA manifold (<1.50)",
                    "Continuous distance from legitimate European cardholder PCA manifold"
            ));
        }
        return pts;
    }

    private RiskLevel mapRiskLevel(int score) {
        var cfg = properties.getScoring();
        if (score >= cfg.getCriticalThreshold()) {
            return RiskLevel.CRITICAL;
        }
        if (score >= cfg.getHighThreshold()) {
            return RiskLevel.HIGH;
        }
        if (score >= cfg.getMediumThreshold()) {
            return RiskLevel.MEDIUM;
        }
        return RiskLevel.LOW;
    }

    private MonitoringVerdict mapVerdict(int score) {
        var cfg = properties.getScoring();
        if (score >= cfg.getCriticalThreshold()) {
            return MonitoringVerdict.BLOCK_RECOMMENDED;
        }
        if (score >= cfg.getHighThreshold()) {
            return MonitoringVerdict.HOLD_FOR_REVIEW;
        }
        if (score >= cfg.getMediumThreshold()) {
            return MonitoringVerdict.STEP_UP_CHALLENGE;
        }
        return MonitoringVerdict.MONITOR_ALLOW;
    }

    private String buildSummary(int score, RiskLevel level, double mlProb, List<ScoreContribution> contributions) {
        List<ScoreContribution> activeContribs = contributions.stream()
                .filter(c -> c.points() > 0)
                .sorted((a, b) -> Integer.compare(b.points(), a.points()))
                .toList();
        if (activeContribs.isEmpty()) {
            return String.format("Score %d/100 (%s, ML p=%.1f%%): Consistent with established account baseline.",
                    score, level, mlProb * 100.0);
        }
        String topFactors = activeContribs.stream()
                .limit(3)
                .map(c -> c.factor() + " (+" + c.points() + ")")
                .collect(Collectors.joining(", "));
        return String.format("Score %d/100 (%s, ML p=%.1f%%). Top drivers: %s.",
                score, level, mlProb * 100.0, topFactors);
    }
}
