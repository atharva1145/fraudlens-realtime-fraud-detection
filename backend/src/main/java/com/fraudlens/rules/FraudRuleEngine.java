package com.fraudlens.rules;

import com.fraudlens.transaction.TransactionRecord;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class FraudRuleEngine {

    private static final Set<String> HIGH_RISK_COUNTRIES = Set.of("KP", "IR", "SY", "MM", "RU", "BY", "VE", "AF", "NG");
    private static final Set<String> HIGH_RISK_MCCS = Set.of(
            "CRYPTO_EXCHANGE", "GAMBLING", "WIRE_TRANSFER", "GIFT_CARDS", "PRECIOUS_METALS", "ADULT_DIGITAL");

    private final FraudRuleRepository ruleRepository;

    public FraudRuleEngine(FraudRuleRepository ruleRepository) {
        this.ruleRepository = ruleRepository;
    }

    public EvaluationOutcome evaluateAll(RuleEvaluationContext ctx) {
        List<FraudRule> activeRules = ruleRepository.findByEnabledTrueOrderByWeightPointsDesc();
        List<RuleHit> activeHits = new ArrayList<>();
        List<RuleHit> shadowHits = new ArrayList<>();

        for (FraudRule rule : activeRules) {
            RuleHit hit = evaluateSingleRule(rule, ctx);
            if (hit != null) {
                if (rule.isShadowMode()) {
                    shadowHits.add(hit);
                } else {
                    activeHits.add(hit);
                }
            }
        }
        return new EvaluationOutcome(activeHits, shadowHits);
    }

    public List<RuleHit> evaluate(RuleEvaluationContext ctx) {
        return evaluateAll(ctx).activeHits();
    }

    private RuleHit evaluateSingleRule(FraudRule rule, RuleEvaluationContext ctx) {
        return switch (rule.getOperator()) {
            case VELOCITY_COUNT_GT -> evalVelocityCount(rule, ctx);
            case VELOCITY_AMOUNT_GT -> evalVelocityAmount(rule, ctx);
            case AMOUNT_GT -> evalAmountGt(rule, ctx);
            case AMOUNT_MULTIPLIER_GT -> evalAmountMultiplier(rule, ctx);
            case NEW_DEVICE -> evalNewDevice(rule, ctx);
            case GEO_MISMATCH -> evalGeoMismatch(rule, ctx);
            case IMPOSSIBLE_TRAVEL -> evalImpossibleTravel(rule, ctx);
            case BALANCE_DRAIN_RATIO -> evalBalanceDrain(rule, ctx);
            case HIGH_RISK_COUNTRY -> evalHighRiskCountry(rule, ctx);
            case HIGH_RISK_MCC -> evalHighRiskMcc(rule, ctx);
            case CARD_PCA_ANOMALY -> evalCardPcaAnomaly(rule, ctx);
            case SHARED_DEVICE_RING -> evalSharedDeviceRing(rule, ctx);
            case MULE_FAN_IN -> evalMuleFanIn(rule, ctx);
        };
    }

    private RuleHit evalVelocityCount(FraudRule rule, RuleEvaluationContext ctx) {
        Instant cutoff = ctx.transactionTimestamp().minus(Duration.ofMinutes(Math.max(1, rule.getWindowMinutes())));
        long countInWindow = ctx.recentTransactions().stream()
                .filter(tx -> !tx.getTimestamp().isBefore(cutoff))
                .count() + 1;
        if (countInWindow > rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    countInWindow + " tx in " + rule.getWindowMinutes() + "m (limit " + (int) rule.getThresholdValue() + ")",
                    "Account executed " + countInWindow + " transactions within " + rule.getWindowMinutes() + " minutes"
            );
        }
        return null;
    }

    private RuleHit evalVelocityAmount(FraudRule rule, RuleEvaluationContext ctx) {
        Instant cutoff = ctx.transactionTimestamp().minus(Duration.ofMinutes(Math.max(1, rule.getWindowMinutes())));
        BigDecimal total = ctx.recentTransactions().stream()
                .filter(tx -> !tx.getTimestamp().isBefore(cutoff))
                .map(TransactionRecord::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .add(ctx.amount());
        if (total.doubleValue() > rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    "$" + total.setScale(2, RoundingMode.HALF_UP) + " in " + rule.getWindowMinutes() + "m",
                    "Cumulative spend of $" + total.setScale(2, RoundingMode.HALF_UP)
                            + " exceeded $" + String.format("%.0f", rule.getThresholdValue())
                            + " within " + rule.getWindowMinutes() + " minutes"
            );
        }
        return null;
    }

    private RuleHit evalAmountGt(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.amount().doubleValue() > rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    "Amount $" + ctx.amount().setScale(2, RoundingMode.HALF_UP) + " > $" + String.format("%.0f", rule.getThresholdValue()),
                    "Single transaction amount exceeded high-value static threshold"
            );
        }
        return null;
    }

    private RuleHit evalAmountMultiplier(FraudRule rule, RuleEvaluationContext ctx) {
        BigDecimal avg = ctx.account().getAvgTransactionAmount();
        if (avg == null || avg.compareTo(BigDecimal.ONE) < 0) {
            return null;
        }
        double ratio = ctx.amount().doubleValue() / avg.doubleValue();
        if (ratio > rule.getThresholdValue() && ctx.amount().doubleValue() > 250.0) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    String.format("%.1fx account avg ($%s vs $%s)", ratio, ctx.amount().setScale(2, RoundingMode.HALF_UP), avg.setScale(2, RoundingMode.HALF_UP)),
                    String.format("Transaction amount is %.1fx higher than account historical average", ratio)
            );
        }
        return null;
    }

    private RuleHit evalNewDevice(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.deviceId() == null || ctx.deviceId().isBlank()) {
            return null;
        }
        Set<String> trusted = ctx.trustedDeviceIds();
        if (!trusted.isEmpty() && !trusted.contains(ctx.deviceId()) && ctx.amount().doubleValue() >= rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    "Unrecognized device " + ctx.deviceId() + " (known: " + trusted.size() + ")",
                    "Transaction initiated from a previously unseen or untrusted device fingerprint"
            );
        }
        return null;
    }

    private RuleHit evalGeoMismatch(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.country() == null || ctx.country().isBlank()) {
            return null;
        }
        String typical = ctx.account().getTypicalCountry();
        if (typical != null && !typical.equalsIgnoreCase(ctx.country()) && ctx.amount().doubleValue() >= rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    "Origin " + ctx.country().toUpperCase() + " != Home " + typical.toUpperCase(),
                    "Transaction location differs from account's established home country"
            );
        }
        return null;
    }

    private RuleHit evalImpossibleTravel(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.country() == null || ctx.country().isBlank() || ctx.recentTransactions().isEmpty()) {
            return null;
        }
        Instant cutoff = ctx.transactionTimestamp().minus(Duration.ofMinutes(Math.max(5, rule.getWindowMinutes())));
        for (TransactionRecord prev : ctx.recentTransactions()) {
            if (prev.getTimestamp().isBefore(cutoff)) {
                break;
            }
            if (prev.getCountry() != null && !prev.getCountry().isBlank()
                    && !prev.getCountry().equalsIgnoreCase(ctx.country())) {
                long minsApart = Math.max(1, Duration.between(prev.getTimestamp(), ctx.transactionTimestamp()).toMinutes());
                return new RuleHit(
                        rule.getRuleCode(),
                        rule.getName(),
                        rule.getCategory(),
                        rule.getSeverity(),
                        rule.getWeightPoints(),
                        prev.getCountry() + " -> " + ctx.country() + " in " + minsApart + "m",
                        "Impossible travel: country changed from " + prev.getCountry() + " to " + ctx.country() + " within " + minsApart + " minutes"
                );
            }
        }
        return null;
    }

    private RuleHit evalBalanceDrain(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.oldBalanceOrig() == null || ctx.oldBalanceOrig().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        double ratio = ctx.amount().doubleValue() / ctx.oldBalanceOrig().doubleValue();
        boolean emptied = ctx.newBalanceOrig() != null && ctx.newBalanceOrig().compareTo(BigDecimal.ONE) <= 0;
        boolean drainType = "TRANSFER".equalsIgnoreCase(ctx.type()) || "CASH_OUT".equalsIgnoreCase(ctx.type()) || "WITHDRAWAL".equalsIgnoreCase(ctx.type());
        if (drainType && (ratio >= rule.getThresholdValue() || emptied) && ctx.amount().doubleValue() >= 500.0) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    String.format("Drained %.0f%% of $%s origin balance", Math.min(100.0, ratio * 100.0), ctx.oldBalanceOrig().setScale(2, RoundingMode.HALF_UP)),
                    "PaySim-style rapid account depletion detected on " + ctx.type() + " transaction"
            );
        }
        return null;
    }

    private RuleHit evalHighRiskCountry(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.country() != null && HIGH_RISK_COUNTRIES.contains(ctx.country().toUpperCase())) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    "High-risk corridor: " + ctx.country().toUpperCase(),
                    "Transaction routed through elevated-risk jurisdiction " + ctx.country().toUpperCase()
            );
        }
        return null;
    }

    private RuleHit evalHighRiskMcc(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.merchantCategory() != null && HIGH_RISK_MCCS.contains(ctx.merchantCategory().toUpperCase())
                && ctx.amount().doubleValue() >= rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    "MCC " + ctx.merchantCategory().toUpperCase() + " ($" + ctx.amount().setScale(2, RoundingMode.HALF_UP) + ")",
                    "High-risk merchant category combined with elevated transaction amount"
            );
        }
        return null;
    }

    private RuleHit evalCardPcaAnomaly(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.pcaAnomalyScore() != null && ctx.pcaAnomalyScore() >= rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    String.format("PCA anomaly index %.2f >= %.2f", ctx.pcaAnomalyScore(), rule.getThresholdValue()),
                    "European card PCA feature vector exhibits strong out-of-distribution fraud signature"
            );
        }
        return null;
    }

    private RuleHit evalSharedDeviceRing(FraudRule rule, RuleEvaluationContext ctx) {
        long deviceLinks = ctx.distinctAccountsOnDevice();
        long ipLinks = ctx.distinctAccountsOnIp();
        long maxLinks = Math.max(deviceLinks, ipLinks);
        if (maxLinks >= rule.getThresholdValue()) {
            String linkSource = deviceLinks >= ipLinks
                    ? "Device " + ctx.deviceId() + " linked across " + (deviceLinks + 1) + " accounts"
                    : "IP " + ctx.ipAddress() + " linked across " + (ipLinks + 1) + " accounts";
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    linkSource,
                    "Cross-account fraud ring indicator: shared endpoint observed across multiple distinct accounts"
            );
        }
        return null;
    }

    private RuleHit evalMuleFanIn(FraudRule rule, RuleEvaluationContext ctx) {
        if (ctx.distinctSendersToDestination() >= rule.getThresholdValue()) {
            return new RuleHit(
                    rule.getRuleCode(),
                    rule.getName(),
                    rule.getCategory(),
                    rule.getSeverity(),
                    rule.getWeightPoints(),
                    (ctx.distinctSendersToDestination() + 1) + " distinct senders -> " + ctx.account().getAccountNumber() + " target",
                    "Mule collector fan-in pattern: multiple unrelated source accounts funneling funds to one beneficiary"
            );
        }
        return null;
    }

    public record EvaluationOutcome(List<RuleHit> activeHits, List<RuleHit> shadowHits) {
    }
}
