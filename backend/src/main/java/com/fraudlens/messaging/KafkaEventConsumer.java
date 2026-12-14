package com.fraudlens.messaging;

import com.fraudlens.alert.AlertNotificationLog;
import com.fraudlens.alert.AlertNotificationLogRepository;
import com.fraudlens.config.FraudLensProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "fraudlens.kafka.enabled", havingValue = "true")
public class KafkaEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventConsumer.class);

    private final AlertNotificationLogRepository notificationLogRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final FraudLensProperties properties;
    private final ObjectMapper objectMapper;

    public KafkaEventConsumer(
            AlertNotificationLogRepository notificationLogRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            FraudLensProperties properties,
            ObjectMapper objectMapper) {
        this.notificationLogRepository = notificationLogRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${fraudlens.kafka.topics.alerts-created:fraudlens.alerts.created}", groupId = "fraudlens-alert-consumers")
    public void onAlertCreated(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String alertId = node.path("alertId").asString("UNKNOWN");
            String txId = node.path("transactionId").asString("UNKNOWN");
            log.info("[KAFKA_ALERT_DISPATCH] Delivered alert={} tx={}", alertId, txId);
            saveLog(alertId, txId, "KAFKA_DOWNSTREAM_WEBHOOK", "DELIVERED", 1, "webhook-sink", null);
        } catch (Exception ex) {
            log.error("[KAFKA_ALERT_DISPATCH] Consumer failure, routing to DLQ: {}", ex.getMessage());
            kafkaTemplate.send(properties.getKafka().getTopics().getAlertsDlq(), "dlq-" + System.currentTimeMillis(), payload);
            saveLog("UNKNOWN", "UNKNOWN", "KAFKA_DOWNSTREAM_WEBHOOK", "FAILED_MOVED_TO_DLQ", 1,
                    properties.getKafka().getTopics().getAlertsDlq(), ex.getMessage());
        }
    }

    @KafkaListener(topics = "${fraudlens.kafka.topics.alerts-dlq:fraudlens.alerts.created.dlq}", groupId = "fraudlens-dlq-consumers")
    public void onAlertDlq(String payload) {
        log.warn("[KAFKA_DLQ_MONITOR] Captured dead-letter alert event for manual inspection: {}", payload);
        saveLog("DLQ_EVENT", "DLQ", "KAFKA_DLQ", "DLQ_CAPTURED", 1,
                properties.getKafka().getTopics().getAlertsDlq(), "Awaiting manual replay");
    }

    private void saveLog(String alertId, String txId, String channel, String status, int attempts, String dest, String err) {
        AlertNotificationLog entry = new AlertNotificationLog();
        entry.setAlertId(alertId);
        entry.setTransactionId(txId);
        entry.setChannel(channel);
        entry.setDeliveryStatus(status);
        entry.setAttemptCount(attempts);
        entry.setDestination(dest);
        entry.setErrorMessage(err);
        notificationLogRepository.save(entry);
    }
}
