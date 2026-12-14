package com.fraudlens.account;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "accounts", indexes = {
        @Index(name = "idx_accounts_number", columnList = "account_number", unique = true),
        @Index(name = "idx_accounts_status", columnList = "status")
})
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, unique = true, length = 64)
    private String accountNumber;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "user_id")
    private PlatformUser owner;

    @Column(name = "account_type", nullable = false, length = 32)
    private String accountType = "CHECKING";

    @Column(name = "currency", nullable = false, length = 8)
    private String currency = "USD";

    @Column(name = "balance", nullable = false, precision = 18, scale = 2)
    private BigDecimal balance = new BigDecimal("10000.00");

    @Column(name = "avg_tx_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal avgTransactionAmount = new BigDecimal("250.00");

    @Column(name = "std_dev_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal stdDevAmount = new BigDecimal("120.00");

    @Column(name = "typical_country", nullable = false, length = 8)
    private String typicalCountry = "US";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private AccountStatus status = AccountStatus.ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_tier", nullable = false, length = 24)
    private RiskTier riskTier = RiskTier.STANDARD;

    @Column(name = "total_transactions", nullable = false)
    private long totalTransactions = 0L;

    @Column(name = "flagged_transactions", nullable = false)
    private long flaggedTransactions = 0L;

    @Column(name = "synthetic_profile", nullable = false)
    private boolean syntheticProfile = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public void setAccountNumber(String accountNumber) {
        this.accountNumber = accountNumber;
    }

    public PlatformUser getOwner() {
        return owner;
    }

    public void setOwner(PlatformUser owner) {
        this.owner = owner;
    }

    public String getAccountType() {
        return accountType;
    }

    public void setAccountType(String accountType) {
        this.accountType = accountType;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public BigDecimal getAvgTransactionAmount() {
        return avgTransactionAmount;
    }

    public void setAvgTransactionAmount(BigDecimal avgTransactionAmount) {
        this.avgTransactionAmount = avgTransactionAmount;
    }

    public BigDecimal getStdDevAmount() {
        return stdDevAmount;
    }

    public void setStdDevAmount(BigDecimal stdDevAmount) {
        this.stdDevAmount = stdDevAmount;
    }

    public String getTypicalCountry() {
        return typicalCountry;
    }

    public void setTypicalCountry(String typicalCountry) {
        this.typicalCountry = typicalCountry;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void setStatus(AccountStatus status) {
        this.status = status;
    }

    public RiskTier getRiskTier() {
        return riskTier;
    }

    public void setRiskTier(RiskTier riskTier) {
        this.riskTier = riskTier;
    }

    public long getTotalTransactions() {
        return totalTransactions;
    }

    public void setTotalTransactions(long totalTransactions) {
        this.totalTransactions = totalTransactions;
    }

    public long getFlaggedTransactions() {
        return flaggedTransactions;
    }

    public void setFlaggedTransactions(long flaggedTransactions) {
        this.flaggedTransactions = flaggedTransactions;
    }

    public boolean isSyntheticProfile() {
        return syntheticProfile;
    }

    public void setSyntheticProfile(boolean syntheticProfile) {
        this.syntheticProfile = syntheticProfile;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
