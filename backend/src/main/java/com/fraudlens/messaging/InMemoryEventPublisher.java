package com.fraudlens.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "fraudlens.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(InMemoryEventPublisher.class);
    private final ApplicationEventPublisher applicationEventPublisher;

    public InMemoryEventPublisher(ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Override
    public void publishTransactionIngested(String transactionId, String sourceAccount, String payloadSummary) {
        log.debug("[IN_MEMORY_BUS] tx.ingested id={} account={} summary={}", transactionId, sourceAccount, payloadSummary);
    }

    @Override
    public void publishTransactionScored(TransactionScoredEvent event) {
        applicationEventPublisher.publishEvent(event);
    }

    @Override
    public void publishAlertCreated(FraudAlertEvent event) {
        log.info("[IN_MEMORY_ALERT_BUS] alert={} tx={} score={} severity={}",
                event.alertId(), event.transactionId(), event.riskScore(), event.severity());
        applicationEventPublisher.publishEvent(event);
    }

    @Override
    public String transportMode() {
        return "IN_MEMORY_EVENT_BUS (Kafka-ready)";
    }
}
