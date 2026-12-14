package com.fraudlens.scoring;

import com.fraudlens.rules.RuleEvaluationContext;
import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class MlScoringService {

    private static final Logger log = LoggerFactory.getLogger(MlScoringService.class);

    private final ObjectMapper objectMapper;
    private String modelName = "FraudLens-Heuristic-Fallback";
    private double intercept = -4.0;
    private List<ModelFeature> features = List.of();

    public MlScoringService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void loadModel() {
        try (InputStream is = new ClassPathResource("models/fraud_ensemble_v1.json").getInputStream()) {
            JsonNode root = objectMapper.readTree(is);
            this.modelName = root.path("modelName").asString("FraudLens-ML-v1");
            this.intercept = root.path("intercept").asDouble(-4.0);
            List<ModelFeature> loaded = new ArrayList<>();
            for (JsonNode f : root.path("features")) {
                loaded.add(new ModelFeature(
                        f.path("name").asString(),
                        f.path("mean").asDouble(),
                        Math.max(1e-6, f.path("scale").asDouble(1.0)),
                        f.path("weight").asDouble()));
            }
            this.features = List.copyOf(loaded);
            log.info("Loaded ML fraud scoring artifact '{}' with {} calibrated features", modelName, features.size());
        } catch (Exception ex) {
            log.warn("Unable to load fraud_ensemble_v1.json, using fallback scoring: {}", ex.getMessage());
        }
    }

    public MlPrediction predict(RuleEvaluationContext ctx) {
        if (features.isEmpty()) {
            return new MlPrediction(modelName, 0.0, List.of());
        }

        Map<String, Double> vector = extractFeatures(ctx);
        double logit = intercept;
        List<FeatureAttribution> attributions = new ArrayList<>();

        for (ModelFeature f : features) {
            double rawVal = vector.getOrDefault(f.name(), 0.0);
            double z = (rawVal - f.mean()) / f.scale();
            double contrib = f.weight() * z;
            logit += contrib;
            if (contrib > 0.15) {
                attributions.add(new FeatureAttribution(f.name(), rawVal, contrib));
            }
        }

        double probability = 1.0 / (1.0 + Math.exp(-Math.max(-20.0, Math.min(20.0, logit))));
        attributions.sort((a, b) -> Double.compare(b.logOddsContribution(), a.logOddsContribution()));
        return new MlPrediction(modelName, Math.round(probability * 10000.0) / 10000.0, attributions);
    }

    private Map<String, Double> extractFeatures(RuleEvaluationContext ctx) {
        double amount = ctx.amount() != null ? ctx.amount().doubleValue() : 0.0;
        double avg = (ctx.account().getAvgTransactionAmount() != null && ctx.account().getAvgTransactionAmount().doubleValue() > 1.0)
                ? ctx.account().getAvgTransactionAmount().doubleValue() : 250.0;
        double ratio = Math.min(15.0, amount / avg);

        boolean isTransferOrCashout = "TRANSFER".equalsIgnoreCase(ctx.type()) || "CASH_OUT".equalsIgnoreCase(ctx.type());
        double drainRatio = 0.0;
        if (isTransferOrCashout && ctx.oldBalanceOrig() != null && ctx.oldBalanceOrig().doubleValue() > 1.0) {
            drainRatio = Math.min(1.0, amount / ctx.oldBalanceOrig().doubleValue());
        }
        double destZeroPattern = 0.0;
        if (isTransferOrCashout && ctx.oldBalanceDest() != null && ctx.oldBalanceDest().compareTo(BigDecimal.ZERO) == 0
                && ctx.newBalanceDest() != null && (ctx.newBalanceDest().compareTo(BigDecimal.ZERO) == 0
                || ctx.newBalanceDest().compareTo(ctx.amount()) == 0)) {
            destZeroPattern = 1.0;
        }

        Set<String> trusted = ctx.trustedDeviceIds();
        double unseenDevice = (ctx.deviceId() != null && !ctx.deviceId().isBlank()
                && !trusted.isEmpty() && !trusted.contains(ctx.deviceId())) ? 1.0 : 0.0;

        double geoMismatch = (ctx.country() != null && !ctx.country().isBlank()
                && ctx.account().getTypicalCountry() != null
                && !ctx.account().getTypicalCountry().equalsIgnoreCase(ctx.country())) ? 1.0 : 0.0;

        Instant cutoff = ctx.transactionTimestamp().minus(Duration.ofMinutes(15));
        double recentVelocity = (double) ctx.recentTransactions().stream()
                .filter(tx -> !tx.getTimestamp().isBefore(cutoff))
                .count();

        double pcaIndex = ctx.pcaAnomalyScore() != null ? ctx.pcaAnomalyScore() : 0.0;

        Map<String, Double> map = new HashMap<>();
        map.put("log_amount", Math.log1p(Math.max(0.0, amount)));
        map.put("amount_to_avg_ratio", ratio);
        map.put("drain_ratio", drainRatio);
        map.put("is_transfer_or_cashout", isTransferOrCashout ? 1.0 : 0.0);
        map.put("dest_zero_pattern", destZeroPattern);
        map.put("unseen_device", unseenDevice);
        map.put("geo_mismatch", geoMismatch);
        map.put("recent_velocity_count", recentVelocity);
        map.put("pca_anomaly_index", pcaIndex);
        return map;
    }

    public String getModelName() {
        return modelName;
    }

    private record ModelFeature(String name, double mean, double scale, double weight) {
    }

    public record FeatureAttribution(String featureName, double rawValue, double logOddsContribution) {
    }

    public record MlPrediction(String modelName, double probability, List<FeatureAttribution> topDrivers) {
    }
}
