package com.fraudlens.config;

import com.fraudlens.account.AccountDtos.*;
import com.fraudlens.account.AccountRepository;
import com.fraudlens.account.AccountService;
import com.fraudlens.account.RiskTier;
import com.fraudlens.account.UserRole;
import com.fraudlens.alert.AlertSeverity;
import com.fraudlens.rules.FraudRule;
import com.fraudlens.rules.FraudRuleRepository;
import com.fraudlens.rules.RuleCategory;
import com.fraudlens.rules.RuleOperator;
import com.fraudlens.transaction.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private final FraudRuleRepository ruleRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final TransactionProcessingService txService;
    private final TransactionRepository txRepository;
    private final FraudLensProperties properties;

    public DataSeeder(
            FraudRuleRepository ruleRepository,
            AccountRepository accountRepository,
            AccountService accountService,
            TransactionProcessingService txService,
            TransactionRepository txRepository,
            FraudLensProperties properties) {
        this.ruleRepository = ruleRepository;
        this.accountRepository = accountRepository;
        this.accountService = accountService;
        this.txService = txService;
        this.txRepository = txRepository;
        this.properties = properties;
    }

    @Override
    public void run(String... args) {
        seedRules();
        if (properties.isSeedDemoData()) {
            seedAccountsAndDevices();
            seedDemoTransactions();
        }
    }

    private void seedRules() {
        if (ruleRepository.count() > 0) {
            return;
        }
        List<FraudRule> rules = List.of(
                rule("VEL_COUNT_5M", "Burst Transaction Velocity",
                        "Triggers when an account submits more than 3 transactions within 5 minutes",
                        RuleCategory.VELOCITY, RuleOperator.VELOCITY_COUNT_GT, 3.0, 5, 25, AlertSeverity.HIGH, false),
                rule("VEL_AMT_15M", "Cumulative Spend Spike",
                        "Triggers when cumulative 15-minute spend exceeds $5,000",
                        RuleCategory.VELOCITY, RuleOperator.VELOCITY_AMOUNT_GT, 5000.0, 15, 22, AlertSeverity.HIGH, false),
                rule("AMT_HIGH_STATIC", "High-Value Transfer Threshold",
                        "Single transaction exceeding $10,000 regulatory monitoring threshold",
                        RuleCategory.AMOUNT_ANOMALY, RuleOperator.AMOUNT_GT, 10000.0, 60, 20, AlertSeverity.MEDIUM, false),
                rule("AMT_MULT_4X", "Account Baseline Multiplier (>4x)",
                        "Amount exceeds 4.0x the account's historical average transaction size",
                        RuleCategory.AMOUNT_ANOMALY, RuleOperator.AMOUNT_MULTIPLIER_GT, 4.0, 60, 22, AlertSeverity.HIGH, false),
                rule("DEV_UNSEEN", "Unrecognized Device Fingerprint",
                        "Transaction >= $400 initiated from a device not in account's trusted device list",
                        RuleCategory.DEVICE_CHANGE, RuleOperator.NEW_DEVICE, 400.0, 60, 24, AlertSeverity.HIGH, false),
                rule("GEO_HOME_MISMATCH", "Cross-Border Origin Mismatch",
                        "Transaction >= $250 originates outside the account holder's established country",
                        RuleCategory.GEO_ANOMALY, RuleOperator.GEO_MISMATCH, 250.0, 60, 18, AlertSeverity.MEDIUM, false),
                rule("GEO_IMPOSSIBLE_TRAVEL", "Impossible Travel Velocity",
                        "Country switched across consecutive transactions within 90 minutes",
                        RuleCategory.GEO_ANOMALY, RuleOperator.IMPOSSIBLE_TRAVEL, 1.0, 90, 32, AlertSeverity.CRITICAL, false),
                rule("PAYSIM_DRAIN_90", "Rapid Account Balance Drain",
                        "Transfer or cash-out drains >= 88% of available origin balance",
                        RuleCategory.BALANCE_DRAIN, RuleOperator.BALANCE_DRAIN_RATIO, 0.88, 60, 30, AlertSeverity.CRITICAL, false),
                rule("CORRIDOR_HIGH_RISK", "Elevated-Risk Jurisdiction Corridor",
                        "Transaction routed from or through elevated-risk country corridor",
                        RuleCategory.GEO_ANOMALY, RuleOperator.HIGH_RISK_COUNTRY, 1.0, 60, 24, AlertSeverity.HIGH, false),
                rule("MCC_HIGH_RISK", "High-Risk Merchant Category",
                        "High-risk MCC (Crypto, Wire Transfer, Gift Cards, Gambling) >= $500",
                        RuleCategory.MERCHANT_RISK, RuleOperator.HIGH_RISK_MCC, 500.0, 60, 18, AlertSeverity.MEDIUM, false),
                rule("CC_PCA_OUTLIER", "European Card PCA Manifold Outlier",
                        "Detects strong divergence on anonymized V1-V28 PCA feature manifold",
                        RuleCategory.CARD_PATTERN, RuleOperator.CARD_PCA_ANOMALY, 2.8, 60, 35, AlertSeverity.CRITICAL, false),
                rule("GRAPH_SHARED_DEV_RING", "Cross-Account Shared Device / IP Ring",
                        "Same device or IP linked to 2+ other distinct accounts in 24h",
                        RuleCategory.GRAPH_RING, RuleOperator.SHARED_DEVICE_RING, 2.0, 1440, 30, AlertSeverity.CRITICAL, false),
                rule("GRAPH_MULE_FAN_IN", "Mule Collector Fan-In Target",
                        "Destination account receives transfers from 2+ other distinct senders in 24h",
                        RuleCategory.GRAPH_RING, RuleOperator.MULE_FAN_IN, 2.0, 1440, 30, AlertSeverity.HIGH, false),
                rule("SHADOW_AMT_2K", "Shadow Test: Mid-Tier $2,000 Watch",
                        "Shadow-mode rule tracking $2k+ transactions without impacting live risk score",
                        RuleCategory.AMOUNT_ANOMALY, RuleOperator.AMOUNT_GT, 2000.0, 60, 15, AlertSeverity.MEDIUM, true)
        );
        ruleRepository.saveAll(rules);
    }

    private FraudRule rule(
            String code, String name, String desc,
            RuleCategory cat, RuleOperator op,
            double threshold, int windowMin, int weight, AlertSeverity severity, boolean shadowMode) {
        FraudRule r = new FraudRule();
        r.setRuleCode(code);
        r.setName(name);
        r.setDescription(desc);
        r.setCategory(cat);
        r.setOperator(op);
        r.setThresholdValue(threshold);
        r.setWindowMinutes(windowMin);
        r.setWeightPoints(weight);
        r.setEnabled(true);
        r.setShadowMode(shadowMode);
        r.setSeverity(severity);
        return r;
    }

    private void seedAccountsAndDevices() {
        if (accountRepository.count() > 0) {
            return;
        }
        var u1 = accountService.createUser(new CreateUserRequest("Aarav Mehta", "aarav.mehta@example.com", "+1-415-555-0101", UserRole.CUSTOMER, "US", true));
        var u2 = accountService.createUser(new CreateUserRequest("Elena Rostova", "elena.rostova@example.com", "+44-20-7946-0192", UserRole.CUSTOMER, "GB", true));
        var u3 = accountService.createUser(new CreateUserRequest("Marcus Chen", "marcus.chen@example.com", "+1-212-555-0184", UserRole.CUSTOMER, "US", true));
        var u4 = accountService.createUser(new CreateUserRequest("Priya Nair", "priya.nair@example.com", "+91-98201-55102", UserRole.CUSTOMER, "IN", true));
        accountService.createUser(new CreateUserRequest("Sophia Vance (Lead Analyst)", "sophia.vance@fraudlens.io", "+1-650-555-0199", UserRole.ANALYST, "US", true));

        accountService.createAccount(new CreateAccountRequest(
                "ACC-DEMO-1001", u1.getUserId(), null, null, "CHECKING", "USD",
                new BigDecimal("24500.00"), new BigDecimal("220.00"), new BigDecimal("95.00"), "US", RiskTier.STANDARD));
        accountService.registerDevice("ACC-DEMO-1001", new RegisterDeviceRequest(
                "DEV-IPHONE-AARAV", "Aarav iPhone 16 Pro", "iOS 19", "172.56.14.22", "US", true, "SEEDER"));

        accountService.createAccount(new CreateAccountRequest(
                "ACC-DEMO-1002", u2.getUserId(), null, null, "CARD", "GBP",
                new BigDecimal("18200.00"), new BigDecimal("310.00"), new BigDecimal("130.00"), "GB", RiskTier.STANDARD));
        accountService.registerDevice("ACC-DEMO-1002", new RegisterDeviceRequest(
                "DEV-MACBOOK-ELENA", "Elena MacBook Air", "macOS", "81.149.22.10", "GB", true, "SEEDER"));

        accountService.createAccount(new CreateAccountRequest(
                "ACC-DEMO-1003", u3.getUserId(), null, null, "WALLET", "USD",
                new BigDecimal("15800.00"), new BigDecimal("180.00"), new BigDecimal("85.00"), "US", RiskTier.STANDARD));
        accountService.registerDevice("ACC-DEMO-1003", new RegisterDeviceRequest(
                "DEV-PIXEL-MARCUS", "Marcus Pixel 9", "Android 15", "98.113.45.8", "US", true, "SEEDER"));

        accountService.createAccount(new CreateAccountRequest(
                "ACC-DEMO-1004", u4.getUserId(), null, null, "WALLET", "USD",
                new BigDecimal("12400.00"), new BigDecimal("150.00"), new BigDecimal("70.00"), "IN", RiskTier.STANDARD));
        accountService.registerDevice("ACC-DEMO-1004", new RegisterDeviceRequest(
                "DEV-ANDROID-PRIYA", "Priya Galaxy S25", "Android 15", "49.36.112.18", "IN", true, "SEEDER"));
    }

    private void seedDemoTransactions() {
        if (txRepository.count() > 0) {
            return;
        }
        Instant now = Instant.now();

        txService.ingestAndEvaluate(new TransactionIngestionRequest(
                "TX-DEMO-001", null, "ACC-DEMO-1001", "MERCH-GROCERY-11",
                TransactionType.CARD_PURCHASE, Channel.POS, new BigDecimal("84.50"), "USD",
                null, null, null, null, "DEV-IPHONE-AARAV", "172.56.14.22", "US", "San Francisco",
                "RETAIL_GROCERY", "Whole Foods Market", "LIVE_API", null, now.minus(45, ChronoUnit.MINUTES), false, false));

        txService.ingestAndEvaluate(new TransactionIngestionRequest(
                "TX-DEMO-002", null, "ACC-DEMO-1002", "MERCH-AIRLINE-02",
                TransactionType.CARD_PURCHASE, Channel.WEB, new BigDecimal("295.00"), "GBP",
                null, null, null, null, "DEV-MACBOOK-ELENA", "81.149.22.10", "GB", "London",
                "TRAVEL", "British Airways", "LIVE_API", null, now.minus(32, ChronoUnit.MINUTES), false, false));

        txService.ingestAndEvaluate(new TransactionIngestionRequest(
                "TX-DEMO-003", null, "ACC-DEMO-1004", "MERCH-CLOUD-09",
                TransactionType.PAYMENT, Channel.MOBILE_APP, new BigDecimal("140.00"), "USD",
                null, null, null, null, "DEV-ANDROID-PRIYA", "49.36.112.18", "IN", "Bengaluru",
                "SOFTWARE", "CloudHost Services", "LIVE_API", null, now.minus(24, ChronoUnit.MINUTES), false, false));

        txService.ingestAndEvaluate(new TransactionIngestionRequest(
                "TX-DEMO-004", null, "ACC-DEMO-1001", "MERCH-CRYPTO-88",
                TransactionType.TRANSFER, Channel.WEB, new BigDecimal("4850.00"), "USD",
                new BigDecimal("24415.50"), new BigDecimal("19565.50"), BigDecimal.ZERO, BigDecimal.ZERO,
                "DEV-TOR-BROWSER-991", "185.220.101.44", "RU", "Unknown Exit",
                "CRYPTO_EXCHANGE", "FastCoin OTC", "LIVE_API", null, now.minus(18, ChronoUnit.MINUTES), true, false));

        txService.ingestAndEvaluate(new TransactionIngestionRequest(
                "TX-DEMO-005", null, "ACC-DEMO-1002", "MERCH-JEWELRY-77",
                TransactionType.CARD_PURCHASE, Channel.POS, new BigDecimal("3400.00"), "GBP",
                null, null, null, null, "DEV-POS-SG-404", "203.116.82.19", "SG", "Singapore",
                "PRECIOUS_METALS", "Marina Gold Vault", "LIVE_API", null, now.minus(14, ChronoUnit.MINUTES), true, false));

        for (int i = 1; i <= 4; i++) {
            txService.ingestAndEvaluate(new TransactionIngestionRequest(
                    "TX-DEMO-VEL-" + i, null, "ACC-DEMO-1003", "MERCH-GIFT-" + i,
                    TransactionType.CARD_PURCHASE, Channel.MOBILE_APP, new BigDecimal("620.00"), "USD",
                    null, null, null, null, "DEV-PIXEL-MARCUS", "98.113.45.8", "US", "New York",
                    "GIFT_CARDS", "QuickCard Digital #" + i, "LIVE_API", null, now.minus(4 - i, ChronoUnit.MINUTES), i >= 4, false));
        }

        txService.ingestAndEvaluate(new TransactionIngestionRequest(
                "TX-DEMO-009", null, "ACC-DEMO-1004", "MULE-DEST-7721",
                TransactionType.TRANSFER, Channel.API, new BigDecimal("12200.00"), "USD",
                new BigDecimal("12260.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                "DEV-UNKNOWN-API-7", "45.83.220.91", "NG", "Lagos",
                "WIRE_TRANSFER", "External Wallet Relay", "LIVE_API", null, now.minus(2, ChronoUnit.MINUTES), true, false));
    }
}
