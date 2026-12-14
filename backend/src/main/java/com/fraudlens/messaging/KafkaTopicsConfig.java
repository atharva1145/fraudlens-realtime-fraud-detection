package com.fraudlens.messaging;

import com.fraudlens.config.FraudLensProperties;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@ConditionalOnProperty(name = "fraudlens.kafka.enabled", havingValue = "true")
public class KafkaTopicsConfig {

    @Bean
    public NewTopic transactionsIngestedTopic(FraudLensProperties props) {
        return TopicBuilder.name(props.getKafka().getTopics().getTransactionsIngested())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic transactionsScoredTopic(FraudLensProperties props) {
        return TopicBuilder.name(props.getKafka().getTopics().getTransactionsScored())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic alertsCreatedTopic(FraudLensProperties props) {
        return TopicBuilder.name(props.getKafka().getTopics().getAlertsCreated())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic alertsDlqTopic(FraudLensProperties props) {
        return TopicBuilder.name(props.getKafka().getTopics().getAlertsDlq())
                .partitions(1)
                .replicas(1)
                .build();
    }
}
