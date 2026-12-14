package com.fraudlens.transaction;

import com.fraudlens.account.Account;
import com.fraudlens.account.AccountService;
import com.fraudlens.account.KnownDevice;
import com.fraudlens.account.KnownDeviceRepository;
import com.fraudlens.alert.AlertService;
import com.fraudlens.alert.FraudAlert;
import com.fraudlens.cases.CaseManagementService;
import com.fraudlens.cases.FraudCase;
import com.fraudlens.config.FraudLensProperties;
import com.fraudlens.config.GlobalExceptionHandler.ResourceNotFoundException;
import com.fraudlens.messaging.EventPublisher;
import com.fraudlens.messaging.TransactionScoredEvent;
import com.fraudlens.rules.FraudRuleEngine;
import com.fraudlens.rules.FraudRuleEngine.EvaluationOutcome;
import com.fraudlens.rules.RuleEvaluationContext;
import com.fraudlens.rules.RuleHit;
import com.fraudlens.scoring.RiskAssessment;
import com.fraudlens.scoring.RiskScoringService;
import com.fraudlens.scoring.ScoreContribution;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class TransactionProcessingService {

    private final TransactionRepository transactionRepository;
    private final TransactionValidationService validationService;
    private final KnownDeviceRepository deviceRepository;
    private final AccountService accountService;
    private final FraudRuleEngine ruleEngine;
    private final RiskScoringService scoringService;
    private final AlertService alertService;
    private final CaseManagementService caseService;
    private final EventPublisher eventPublisher;
    private final FraudLensProperties properties;
    private final ObjectMapper objectMapper;

    public TransactionProcessingService(
            TransactionRepository transactionRepository,
            TransactionValidationService validationService,
            KnownDeviceRepository deviceRepository,
            AccountService accountService,
            FraudRuleEngine ruleEngine,
            RiskScoringService scoringService,
            AlertService alertService,
            CaseManagementService caseService,
            EventPublisher eventPublisher,
            FraudLensProperties properties,
            ObjectMapper objectMapper) {
        this.transactionRepository = transactionRepository;
        this.validationService = validationService;
        this.deviceRepository = deviceRepository;
        this.accountService = accountService;
        this.ruleEngine = ruleEngine;
        this.scoringService = scoringService;
        this.alertService = alertService;
        this.caseService = caseService;
        this.eventPublisher = eventPublisher;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public TransactionEvaluationResponse ingestAndEvaluate(TransactionIngestionRequest req) {
        long startNs = System.nanoTime();
        String txId = (req.transactionId() != null && !req.transactionId().isBlank())
                ? req.transactionId().trim()
                : "TX-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();

        Account sourceAccount = validationService.validateAndResolveSourceAccount(req, txId);
        Instant txTime = req.timestamp() != null ? req.timestamp() : Instant.now();
        String datasetSource = req.datasetSource() != null && !req.datasetSource().isBlank()
                ? req.datasetSource().toUpperCase() : "LIVE_API";

        eventPublisher.publishTransactionIngested(
                txId,
                sourceAccount.getAccountNumber(),
                req.type() + " $" + req.amount() + " " + req.currency().toUpperCase());

        List<TransactionRecord> recentTxs = transactionRepository
                .findBySourceAccountAndTimestampBetweenOrderByTimestampDesc(
                        sourceAccount.getAccountNumber(),
                        txTime.minus(Duration.ofHours(2)),
                        txTime.plus(Duration.ofSeconds(1)));
        List<KnownDevice> knownDevices = deviceRepository.findByAccountNumberOrderByLastSeenAtDesc(sourceAccount.getAccountNumber());

        Instant graphWindowStart = txTime.minus(Duration.ofHours(24));
        long sharedDeviceAccounts = (req.deviceId() != null && !req.deviceId().isBlank())
                ? transactionRepository.countOtherAccountsUsingDevice(req.deviceId(), graphWindowStart, sourceAccount.getAccountNumber())
                : 0L;
        long sharedIpAccounts = (req.ipAddress() != null && !req.ipAddress().isBlank())
                ? transactionRepository.countOtherAccountsUsingIp(req.ipAddress(), graphWindowStart, sourceAccount.getAccountNumber())
                : 0L;
        long muleFanInSenders = transactionRepository.countOtherSendersToDestination(
                req.destinationAccount().trim(), graphWindowStart, sourceAccount.getAccountNumber());

        RuleEvaluationContext ctx = new RuleEvaluationContext(
                sourceAccount,
                recentTxs,
                knownDevices,
                txTime,
                req.amount(),
                req.type().name(),
                req.deviceId(),
                req.ipAddress(),
                req.country(),
                req.merchantCategory(),
                req.oldBalanceOrig(),
                req.newBalanceOrig(),
                req.oldBalanceDest(),
                req.newBalanceDest(),
                req.pcaAnomalyScore(),
                sharedDeviceAccounts,
                sharedIpAccounts,
                muleFanInSenders);

        EvaluationOutcome outcome = ruleEngine.evaluateAll(ctx);
        RiskAssessment assessment = scoringService.score(ctx, outcome.activeHits(), outcome.shadowHits());
        long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);

        TransactionRecord record = new TransactionRecord();
        record.setTransactionId(txId);
        record.setIdempotencyKey(req.idempotencyKey() != null && !req.idempotencyKey().isBlank() ? req.idempotencyKey().trim() : null);
        record.setSourceAccount(sourceAccount.getAccountNumber());
        record.setDestinationAccount(req.destinationAccount().trim());
        record.setType(req.type());
        record.setChannel(req.channel() != null ? req.channel() : Channel.API);
        record.setAmount(req.amount());
        record.setCurrency(req.currency().trim().toUpperCase());
        record.setOldBalanceOrig(req.oldBalanceOrig());
        record.setNewBalanceOrig(req.newBalanceOrig());
        record.setOldBalanceDest(req.oldBalanceDest());
        record.setNewBalanceDest(req.newBalanceDest());
        record.setDeviceId(req.deviceId());
        record.setIpAddress(req.ipAddress());
        record.setCountry(req.country() != null ? req.country().toUpperCase() : null);
        record.setCity(req.city());
        record.setMerchantCategory(req.merchantCategory());
        record.setMerchantName(req.merchantName());
        record.setDatasetSource(datasetSource);
        record.setPcaAnomalyScore(req.pcaAnomalyScore());
        record.setMlFraudProbability(assessment.mlFraudProbability());
        record.setTimestamp(txTime);
        record.setRiskScore(assessment.riskScore());
        record.setRiskLevel(assessment.riskLevel());
        record.setVerdict(assessment.verdict());
        record.setFlagged(assessment.flagged());
        record.setRulesTriggeredCount(outcome.activeHits().size());
        record.setTriggeredRulesSummary(outcome.activeHits().isEmpty() ? "NONE"
                : outcome.activeHits().stream().map(RuleHit::ruleCode).collect(Collectors.joining(", ")));
        record.setShadowRulesSummary(outcome.shadowHits().isEmpty() ? "NONE"
                : outcome.shadowHits().stream().map(RuleHit::ruleCode).collect(Collectors.joining(", ")));
        record.setExplanationJson(serializeExplanation(assessment));
        record.setGroundTruthFraud(req.groundTruthFraud());
        record.setProcessingTimeMs(elapsedMs);

        TransactionRecord saved = transactionRepository.save(record);

        accountService.recordTransactionMetrics(
                sourceAccount,
                req.amount(),
                assessment.flagged(),
                req.deviceId(),
                req.ipAddress(),
                req.country());

        String alertId = null;
        String caseId = null;
        if (assessment.flagged()) {
            FraudAlert alert = alertService.createAlertForTransaction(saved, assessment);
            alertId = alert.getAlertId();
            if (assessment.riskScore() >= properties.getScoring().getAutoCaseThreshold()) {
                FraudCase fraudCase = caseService.openCaseForAlert(saved, alert);
                caseId = fraudCase.getCaseId();
            }
        }

        TransactionScoredEvent scoredEvent = new TransactionScoredEvent(
                saved.getTransactionId(),
                saved.getSourceAccount(),
                saved.getDestinationAccount(),
                saved.getAmount(),
                saved.getCurrency(),
                saved.getRiskScore(),
                saved.getRiskLevel().name(),
                saved.getVerdict().name(),
                saved.isFlagged(),
                saved.getTimestamp());
        eventPublisher.publishTransactionScored(scoredEvent);
        alertService.broadcastTransactionScored(scoredEvent);

        return new TransactionEvaluationResponse(
                saved.getTransactionId(),
                saved.getSourceAccount(),
                saved.getDestinationAccount(),
                saved.getType(),
                saved.getChannel(),
                saved.getAmount(),
                saved.getCurrency(),
                saved.getTimestamp(),
                saved.getRiskScore(),
                saved.getRiskLevel(),
                saved.getVerdict(),
                saved.isFlagged(),
                assessment.mlFraudProbability(),
                alertId,
                caseId,
                assessment.ruleHits(),
                assessment.shadowHits(),
                assessment.contributions(),
                assessment.summaryExplanation(),
                saved.getProcessingTimeMs(),
                properties.getMode(),
                false,
                properties.getDisclaimer());
    }

    @Transactional
    public List<TransactionEvaluationResponse> ingestBatch(List<TransactionIngestionRequest> requests) {
        List<TransactionEvaluationResponse> responses = new ArrayList<>(requests.size());
        for (TransactionIngestionRequest req : requests) {
            responses.add(ingestAndEvaluate(req));
        }
        return responses;
    }

    @Transactional(readOnly = true)
    public List<TransactionRecord> listTransactions(Boolean flaggedOnly, String accountNumber) {
        if (accountNumber != null && !accountNumber.isBlank()) {
            return transactionRepository.findTop50BySourceAccountOrderByTimestampDesc(accountNumber.trim());
        }
        if (Boolean.TRUE.equals(flaggedOnly)) {
            return transactionRepository.findTop100ByFlaggedTrueOrderByTimestampDesc();
        }
        return transactionRepository.findTop100ByOrderByTimestampDesc();
    }

    @Transactional(readOnly = true)
    public TransactionRecord getTransaction(String transactionId) {
        return transactionRepository.findByTransactionId(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found: " + transactionId));
    }

    private String serializeExplanation(RiskAssessment assessment) {
        try {
            return objectMapper.writeValueAsString(new StoredExplanation(
                    assessment.summaryExplanation(),
                    assessment.mlFraudProbability(),
                    assessment.ruleHits(),
                    assessment.shadowHits(),
                    assessment.contributions()));
        } catch (Exception ex) {
            return assessment.summaryExplanation();
        }
    }

    public record StoredExplanation(
            String summary,
            double mlFraudProbability,
            List<RuleHit> ruleHits,
            List<RuleHit> shadowHits,
            List<ScoreContribution> contributions
    ) {
    }
}
