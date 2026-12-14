package com.fraudlens.dataset;

import com.fraudlens.account.AccountRepository;
import com.fraudlens.account.AccountStatus;
import com.fraudlens.alert.AlertStatus;
import com.fraudlens.alert.FraudAlertRepository;
import com.fraudlens.cases.CaseStatus;
import com.fraudlens.cases.FraudCaseRepository;
import com.fraudlens.config.FraudLensProperties;
import com.fraudlens.messaging.EventPublisher;
import com.fraudlens.rules.FraudRuleRepository;
import com.fraudlens.scoring.MlScoringService;
import com.fraudlens.transaction.RiskLevel;
import com.fraudlens.transaction.TransactionRecord;
import com.fraudlens.transaction.TransactionRepository;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private static final DateTimeFormatter BUCKET_FMT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC);

    private final TransactionRepository transactionRepository;
    private final FraudAlertRepository alertRepository;
    private final FraudCaseRepository caseRepository;
    private final AccountRepository accountRepository;
    private final FraudRuleRepository ruleRepository;
    private final EventPublisher eventPublisher;
    private final MlScoringService mlScoringService;
    private final FraudLensProperties properties;

    public DashboardController(
            TransactionRepository transactionRepository,
            FraudAlertRepository alertRepository,
            FraudCaseRepository caseRepository,
            AccountRepository accountRepository,
            FraudRuleRepository ruleRepository,
            EventPublisher eventPublisher,
            MlScoringService mlScoringService,
            FraudLensProperties properties) {
        this.transactionRepository = transactionRepository;
        this.alertRepository = alertRepository;
        this.caseRepository = caseRepository;
        this.accountRepository = accountRepository;
        this.ruleRepository = ruleRepository;
        this.eventPublisher = eventPublisher;
        this.mlScoringService = mlScoringService;
        this.properties = properties;
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        long totalTx = transactionRepository.count();
        long flaggedTx = transactionRepository.countByFlaggedTrue();
        double flaggedRate = totalTx == 0 ? 0.0 : Math.round((flaggedTx * 10000.0) / totalTx) / 100.0;
        long openAlerts = alertRepository.countByStatusIn(List.of(AlertStatus.NEW, AlertStatus.ACKNOWLEDGED, AlertStatus.INVESTIGATING));
        long openCases = caseRepository.countByStatusIn(List.of(CaseStatus.OPEN, CaseStatus.IN_REVIEW, CaseStatus.ESCALATED));
        long totalAccounts = accountRepository.count();
        long frozenAccounts = accountRepository.findByStatus(AccountStatus.FROZEN).size();
        long activeRules = ruleRepository.findByEnabledTrueOrderByWeightPointsDesc().size();

        Map<String, Long> riskDistribution = new LinkedHashMap<>();
        for (RiskLevel level : RiskLevel.values()) {
            riskDistribution.put(level.name(), transactionRepository.countByRiskLevel(level));
        }

        List<TransactionRecord> recent = transactionRepository.findTop100ByOrderByTimestampDesc();
        Map<String, Long> channelBreakdown = new LinkedHashMap<>();
        for (TransactionRecord tx : recent) {
            channelBreakdown.merge(tx.getChannel().name(), 1L, Long::sum);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("monitoringMode", properties.getMode());
        resp.put("actualBankingAuthorization", false);
        resp.put("disclaimer", properties.getDisclaimer());
        resp.put("eventTransport", eventPublisher.transportMode());
        resp.put("mlModelName", mlScoringService.getModelName());
        resp.put("totalTransactions", totalTx);
        resp.put("flaggedTransactions", flaggedTx);
        resp.put("flaggedRatePercent", flaggedRate);
        resp.put("averageRiskScore", Math.round(transactionRepository.averageRiskScore() * 10.0) / 10.0);
        resp.put("averageProcessingMs", Math.round(transactionRepository.averageProcessingTimeMs() * 10.0) / 10.0);
        resp.put("openAlerts", openAlerts);
        resp.put("openCases", openCases);
        resp.put("totalAccounts", totalAccounts);
        resp.put("frozenAccounts", frozenAccounts);
        resp.put("activeRules", activeRules);
        resp.put("riskDistribution", riskDistribution);
        resp.put("channelBreakdown", channelBreakdown);
        return resp;
    }

    @GetMapping("/timeseries")
    public List<TimeseriesPoint> timeseries() {
        List<TransactionRecord> ordered = transactionRepository.findTop200ByOrderByTimestampAsc();
        Map<String, BucketAcc> buckets = new LinkedHashMap<>();

        for (TransactionRecord tx : ordered) {
            long fiveMinEpoch = (tx.getTimestamp().getEpochSecond() / 300L) * 300L;
            String label = BUCKET_FMT.format(java.time.Instant.ofEpochSecond(fiveMinEpoch));
            BucketAcc acc = buckets.computeIfAbsent(label, k -> new BucketAcc());
            acc.total++;
            if (tx.isFlagged()) {
                acc.flagged++;
            }
            acc.scoreSum += tx.getRiskScore();
        }

        List<TimeseriesPoint> result = new ArrayList<>();
        for (Map.Entry<String, BucketAcc> entry : buckets.entrySet()) {
            BucketAcc a = entry.getValue();
            double avgScore = a.total == 0 ? 0.0 : Math.round((a.scoreSum * 10.0) / a.total) / 10.0;
            result.add(new TimeseriesPoint(entry.getKey(), a.total, a.flagged, avgScore));
        }
        if (result.size() > 16) {
            return result.subList(result.size() - 16, result.size());
        }
        return result;
    }

    public record TimeseriesPoint(String bucketUtc, int totalCount, int flaggedCount, double avgRiskScore) {
    }

    private static class BucketAcc {
        int total;
        int flagged;
        long scoreSum;
    }
}
