package com.fraudlens.alert;

import com.fraudlens.cases.AuditService;
import com.fraudlens.config.GlobalExceptionHandler.ResourceNotFoundException;
import com.fraudlens.messaging.EventPublisher;
import com.fraudlens.messaging.FraudAlertEvent;
import com.fraudlens.scoring.RiskAssessment;
import com.fraudlens.security.SecurityUtils;
import com.fraudlens.transaction.RiskLevel;
import com.fraudlens.transaction.TransactionRecord;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class AlertService {

    private final FraudAlertRepository alertRepository;
    private final AlertNotificationLogRepository notificationLogRepository;
    private final AuditService auditService;
    private final EventPublisher eventPublisher;
    private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public AlertService(
            FraudAlertRepository alertRepository,
            AlertNotificationLogRepository notificationLogRepository,
            AuditService auditService,
            EventPublisher eventPublisher) {
        this.alertRepository = alertRepository;
        this.notificationLogRepository = notificationLogRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("connected").data("FraudLens alert stream active"));
        } catch (IOException ex) {
            emitters.remove(emitter);
        }
        return emitter;
    }

    @Transactional
    public FraudAlert createAlertForTransaction(TransactionRecord tx, RiskAssessment assessment) {
        return alertRepository.findByTransactionId(tx.getTransactionId()).orElseGet(() -> {
            FraudAlert alert = new FraudAlert();
            alert.setAlertId("ALT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            alert.setTransactionId(tx.getTransactionId());
            alert.setAccountNumber(tx.getSourceAccount());
            alert.setRiskScore(assessment.riskScore());
            alert.setSeverity(mapSeverity(assessment.riskLevel()));
            alert.setStatus(AlertStatus.NEW);
            alert.setTitle(buildTitle(tx, assessment));
            alert.setSummary(assessment.summaryExplanation());
            alert.setTriggeredRules(tx.getTriggeredRulesSummary());
            FraudAlert saved = alertRepository.save(alert);

            auditService.record(
                    "ALERT",
                    saved.getAlertId(),
                    "ALERT_CREATED",
                    "ALERT_SERVICE",
                    null,
                    saved.getStatus().name(),
                    saved.getTitle());

            FraudAlertEvent event = new FraudAlertEvent(
                    saved.getAlertId(),
                    saved.getTransactionId(),
                    saved.getAccountNumber(),
                    saved.getRiskScore(),
                    saved.getSeverity().name(),
                    saved.getTitle(),
                    saved.getSummary(),
                    Instant.now()
            );
            eventPublisher.publishAlertCreated(event);
            recordNotification(saved.getAlertId(), saved.getTransactionId(),
                    eventPublisher.transportMode().contains("KAFKA") ? "KAFKA_EVENT_BUS" : "SSE_STREAM+WEBHOOK_SIM",
                    "DELIVERED", 1, "soc-triage-dashboard", null);
            broadcastAlert(saved);
            return saved;
        });
    }

    @Transactional
    public AlertNotificationLog recordNotification(
            String alertId,
            String transactionId,
            String channel,
            String status,
            int attempts,
            String destination,
            String errorMessage) {
        AlertNotificationLog log = new AlertNotificationLog();
        log.setAlertId(alertId);
        log.setTransactionId(transactionId);
        log.setChannel(channel);
        log.setDeliveryStatus(status);
        log.setAttemptCount(attempts);
        log.setDestination(destination);
        log.setErrorMessage(errorMessage);
        return notificationLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public List<AlertNotificationLog> listNotificationLogs() {
        return notificationLogRepository.findTop100ByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public List<FraudAlert> listAlerts(AlertStatus status) {
        if (status != null) {
            return alertRepository.findByStatusOrderByCreatedAtDesc(status);
        }
        return alertRepository.findTop100ByOrderByCreatedAtDesc();
    }

    @Transactional
    public FraudAlert updateStatus(String alertId, AlertStatus nextStatus, String actor, String notes) {
        FraudAlert alert = alertRepository.findByAlertId(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + alertId));
        String effectiveActor = SecurityUtils.currentActor(actor);
        String prev = alert.getStatus().name();
        alert.setStatus(nextStatus);
        if (nextStatus == AlertStatus.ACKNOWLEDGED || nextStatus == AlertStatus.INVESTIGATING || nextStatus == AlertStatus.RESOLVED) {
            alert.setAcknowledgedAt(Instant.now());
            alert.setAcknowledgedBy(effectiveActor);
        }
        FraudAlert saved = alertRepository.save(alert);
        auditService.record(
                "ALERT",
                alertId,
                "ALERT_STATUS_CHANGED",
                effectiveActor,
                prev,
                nextStatus.name(),
                notes != null ? notes : "Alert triaged");
        return saved;
    }

    public void broadcastTransactionScored(Object payload) {
        broadcastEvent("transaction-scored", payload);
    }

    private void broadcastAlert(FraudAlert alert) {
        broadcastEvent("fraud-alert", alert);
    }

    private void broadcastEvent(String eventName, Object payload) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (IOException ex) {
                emitters.remove(emitter);
            }
        }
    }

    private AlertSeverity mapSeverity(RiskLevel level) {
        return switch (level) {
            case CRITICAL -> AlertSeverity.CRITICAL;
            case HIGH -> AlertSeverity.HIGH;
            case MEDIUM, LOW -> AlertSeverity.MEDIUM;
        };
    }

    private String buildTitle(TransactionRecord tx, RiskAssessment assessment) {
        return assessment.riskLevel() + " Risk " + tx.getType() + " ($" + tx.getAmount() + ") on " + tx.getSourceAccount();
    }
}
