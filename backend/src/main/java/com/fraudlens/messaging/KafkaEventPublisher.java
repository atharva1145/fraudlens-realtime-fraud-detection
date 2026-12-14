package com.fraudlens.messaging;

import com.fraudlens.config.FraudLensProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "fraudlens.kafka.enabled", havingValue = "true")
public class KafkaEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final FraudLensProperties properties;
    private final ObjectMapper objectMapper;

    public KafkaEventPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            FraudLensProperties properties,
            ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publishTransactionIngested(String transactionId, String sourceAccount, String payloadSummary) {
        send(properties.getKafka().getTopics().getTransactionsIngested(), transactionId, payloadSummary);
    }

    @Override
    public void publishTransactionScored(TransactionScoredEvent event) {
        send(properties.getKafka().getTopics().getTransactionsScored(), event.transactionId(), serialize(event));
    }

    @Override
    public void publishAlertCreated(FraudAlertEvent event) {
        String topic = properties.getKafka().getTopics().getAlertsCreated();
        String payload = serialize(event);
        try {
            kafkaTemplate.send(topic, event.alertId(), payload).whenComplete((res, ex) -> {
                if (ex != null) {
                    routeToDlq(event.alertId(), payload, ex.getMessage());
                }
            });
        } catch (Exception ex) {
            routeToDlq(event.alertId(), payload, ex.getMessage());
        }
    }

    @Override
    public String transportMode() {
        return "APACHE_KAFKA (DLQ-enabled)";
    }

    private void routeToDlq(String key, String payload, String reason) {
        String dlq = properties.getKafka().getTopics().getAlertsDlq();
        log.error("Routing alert {} to Kafka DLQ {} due to: {}", key, dlq, reason);
        try {
            kafkaTemplate.send(dlq, key, payload);
        } catch (Exception dlqEx) {
            log.error("Failed to publish to DLQ {}: {}", dlq, dlqEx.getMessage());
        }
    }

    private void send(String topic, String key, String payload) {
        try {
            kafkaTemplate.send(topic, key, payload);
        } catch (Exception ex) {
            log.warn("Kafka send failed for topic={} key={}: {}", topic, key, ex.getMessage());
        }
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return String.valueOf(value);
        }
    }
}
