package com.fraudlens.transaction;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "transactions", indexes = {
        @Index(name = "idx_tx_id", columnList = "transaction_id", unique = true),
        @Index(name = "idx_tx_idempotency", columnList = "idempotency_key", unique = true),
        @Index(name = "idx_tx_source_ts", columnList = "source_account,tx_timestamp"),
        @Index(name = "idx_tx_flagged_ts", columnList = "flagged,tx_timestamp")
})
public class TransactionRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false, unique = true, length = 64)
    private String transactionId;

    @Column(name = "idempotency_key", unique = true, length = 80)
    private String idempotencyKey;

    @Column(name = "source_account", nullable = false, length = 64)
    private String sourceAccount;

    @Column(name = "destination_account", nullable = false, length = 64)
    private String destinationAccount;

    @Enumerated(EnumType.STRING)
    @Column(name = "tx_type", nullable = false, length = 24)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 24)
    private Channel channel = Channel.API;

    @Column(name = "amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 8)
    private String currency = "USD";

    @Column(name = "old_balance_orig", precision = 18, scale = 2)
    private BigDecimal oldBalanceOrig;

    @Column(name = "new_balance_orig", precision = 18, scale = 2)
    private BigDecimal newBalanceOrig;

    @Column(name = "old_balance_dest", precision = 18, scale = 2)
    private BigDecimal oldBalanceDest;

    @Column(name = "new_balance_dest", precision = 18, scale = 2)
    private BigDecimal newBalanceDest;

    @Column(name = "device_id", length = 128)
    private String deviceId;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "country", length = 8)
    private String country;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "merchant_category", length = 64)
    private String merchantCategory;

    @Column(name = "merchant_name", length = 120)
    private String merchantName;

    @Column(name = "dataset_source", nullable = false, length = 32)
    private String datasetSource = "LIVE_API";

    @Column(name = "pca_anomaly_score")
    private Double pcaAnomalyScore;

    @Column(name = "ml_fraud_probability")
    private Double mlFraudProbability;

    @Column(name = "tx_timestamp", nullable = false)
    private Instant timestamp;

    @Column(name = "risk_score", nullable = false)
    private int riskScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 16)
    private RiskLevel riskLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "verdict", nullable = false, length = 24)
    private MonitoringVerdict verdict;

    @Column(name = "flagged", nullable = false)
    private boolean flagged;

    @Column(name = "rules_triggered_count", nullable = false)
    private int rulesTriggeredCount;

    @Column(name = "triggered_rules_summary", length = 500)
    private String triggeredRulesSummary;

    @Column(name = "shadow_rules_summary", length = 500)
    private String shadowRulesSummary;

    @Column(name = "explanation_json", columnDefinition = "TEXT")
    private String explanationJson;

    @Column(name = "ground_truth_fraud")
    private Boolean groundTruthFraud;

    @Column(name = "processing_time_ms", nullable = false)
    private long processingTimeMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (timestamp == null) {
            timestamp = createdAt;
        }
    }

    public Long getId() {
        return id;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getSourceAccount() {
        return sourceAccount;
    }

    public void setSourceAccount(String sourceAccount) {
        this.sourceAccount = sourceAccount;
    }

    public String getDestinationAccount() {
        return destinationAccount;
    }

    public void setDestinationAccount(String destinationAccount) {
        this.destinationAccount = destinationAccount;
    }

    public TransactionType getType() {
        return type;
    }

    public void setType(TransactionType type) {
        this.type = type;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getOldBalanceOrig() {
        return oldBalanceOrig;
    }

    public void setOldBalanceOrig(BigDecimal oldBalanceOrig) {
        this.oldBalanceOrig = oldBalanceOrig;
    }

    public BigDecimal getNewBalanceOrig() {
        return newBalanceOrig;
    }

    public void setNewBalanceOrig(BigDecimal newBalanceOrig) {
        this.newBalanceOrig = newBalanceOrig;
    }

    public BigDecimal getOldBalanceDest() {
        return oldBalanceDest;
    }

    public void setOldBalanceDest(BigDecimal oldBalanceDest) {
        this.oldBalanceDest = oldBalanceDest;
    }

    public BigDecimal getNewBalanceDest() {
        return newBalanceDest;
    }

    public void setNewBalanceDest(BigDecimal newBalanceDest) {
        this.newBalanceDest = newBalanceDest;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getMerchantCategory() {
        return merchantCategory;
    }

    public void setMerchantCategory(String merchantCategory) {
        this.merchantCategory = merchantCategory;
    }

    public String getMerchantName() {
        return merchantName;
    }

    public void setMerchantName(String merchantName) {
        this.merchantName = merchantName;
    }

    public String getDatasetSource() {
        return datasetSource;
    }

    public void setDatasetSource(String datasetSource) {
        this.datasetSource = datasetSource;
    }

    public Double getPcaAnomalyScore() {
        return pcaAnomalyScore;
    }

    public void setPcaAnomalyScore(Double pcaAnomalyScore) {
        this.pcaAnomalyScore = pcaAnomalyScore;
    }

    public Double getMlFraudProbability() {
        return mlFraudProbability;
    }

    public void setMlFraudProbability(Double mlFraudProbability) {
        this.mlFraudProbability = mlFraudProbability;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public int getRiskScore() {
        return riskScore;
    }

    public void setRiskScore(int riskScore) {
        this.riskScore = riskScore;
    }

    public RiskLevel getRiskLevel() {
        return riskLevel;
    }

    public void setRiskLevel(RiskLevel riskLevel) {
        this.riskLevel = riskLevel;
    }

    public MonitoringVerdict getVerdict() {
        return verdict;
    }

    public void setVerdict(MonitoringVerdict verdict) {
        this.verdict = verdict;
    }

    public boolean isFlagged() {
        return flagged;
    }

    public void setFlagged(boolean flagged) {
        this.flagged = flagged;
    }

    public int getRulesTriggeredCount() {
        return rulesTriggeredCount;
    }

    public void setRulesTriggeredCount(int rulesTriggeredCount) {
        this.rulesTriggeredCount = rulesTriggeredCount;
    }

    public String getTriggeredRulesSummary() {
        return triggeredRulesSummary;
    }

    public void setTriggeredRulesSummary(String triggeredRulesSummary) {
        this.triggeredRulesSummary = triggeredRulesSummary;
    }

    public String getShadowRulesSummary() {
        return shadowRulesSummary;
    }

    public void setShadowRulesSummary(String shadowRulesSummary) {
        this.shadowRulesSummary = shadowRulesSummary;
    }

    public String getExplanationJson() {
        return explanationJson;
    }

    public void setExplanationJson(String explanationJson) {
        this.explanationJson = explanationJson;
    }

    public Boolean getGroundTruthFraud() {
        return groundTruthFraud;
    }

    public void setGroundTruthFraud(Boolean groundTruthFraud) {
        this.groundTruthFraud = groundTruthFraud;
    }

    public long getProcessingTimeMs() {
        return processingTimeMs;
    }

    public void setProcessingTimeMs(long processingTimeMs) {
        this.processingTimeMs = processingTimeMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
