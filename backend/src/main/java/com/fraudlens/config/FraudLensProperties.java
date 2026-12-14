package com.fraudlens.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "fraudlens")
public class FraudLensProperties {

    private String mode = "EXPERIMENTAL_MONITORING";
    private String disclaimer = "Experimental fraud monitoring and risk scoring platform. Does NOT perform actual banking authorization or settlement.";
    private boolean seedDemoData = true;
    private Security security = new Security();
    private Kafka kafka = new Kafka();
    private Scoring scoring = new Scoring();

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getDisclaimer() {
        return disclaimer;
    }

    public void setDisclaimer(String disclaimer) {
        this.disclaimer = disclaimer;
    }

    public boolean isSeedDemoData() {
        return seedDemoData;
    }

    public void setSeedDemoData(boolean seedDemoData) {
        this.seedDemoData = seedDemoData;
    }

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security security) {
        this.security = security;
    }

    public Kafka getKafka() {
        return kafka;
    }

    public void setKafka(Kafka kafka) {
        this.kafka = kafka;
    }

    public Scoring getScoring() {
        return scoring;
    }

    public void setScoring(Scoring scoring) {
        this.scoring = scoring;
    }

    public static class Security {
        private String jwtSecret = "FraudLens-Dev-Secret-Key-Change-In-Production-2026-Minimum-32-Chars";
        private long tokenTtlMinutes = 480;

        public String getJwtSecret() {
            return jwtSecret;
        }

        public void setJwtSecret(String jwtSecret) {
            this.jwtSecret = jwtSecret;
        }

        public long getTokenTtlMinutes() {
            return tokenTtlMinutes;
        }

        public void setTokenTtlMinutes(long tokenTtlMinutes) {
            this.tokenTtlMinutes = tokenTtlMinutes;
        }
    }

    public static class Kafka {
        private boolean enabled = false;
        private Topics topics = new Topics();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Topics getTopics() {
            return topics;
        }

        public void setTopics(Topics topics) {
            this.topics = topics;
        }
    }

    public static class Topics {
        private String transactionsIngested = "fraudlens.transactions.ingested";
        private String transactionsScored = "fraudlens.transactions.scored";
        private String alertsCreated = "fraudlens.alerts.created";
        private String alertsDlq = "fraudlens.alerts.created.dlq";

        public String getTransactionsIngested() {
            return transactionsIngested;
        }

        public void setTransactionsIngested(String transactionsIngested) {
            this.transactionsIngested = transactionsIngested;
        }

        public String getTransactionsScored() {
            return transactionsScored;
        }

        public void setTransactionsScored(String transactionsScored) {
            this.transactionsScored = transactionsScored;
        }

        public String getAlertsCreated() {
            return alertsCreated;
        }

        public void setAlertsCreated(String alertsCreated) {
            this.alertsCreated = alertsCreated;
        }

        public String getAlertsDlq() {
            return alertsDlq;
        }

        public void setAlertsDlq(String alertsDlq) {
            this.alertsDlq = alertsDlq;
        }
    }

    public static class Scoring {
        private int mediumThreshold = 35;
        private int highThreshold = 60;
        private int criticalThreshold = 82;
        private int alertThreshold = 60;
        private int autoCaseThreshold = 60;

        public int getMediumThreshold() {
            return mediumThreshold;
        }

        public void setMediumThreshold(int mediumThreshold) {
            this.mediumThreshold = mediumThreshold;
        }

        public int getHighThreshold() {
            return highThreshold;
        }

        public void setHighThreshold(int highThreshold) {
            this.highThreshold = highThreshold;
        }

        public int getCriticalThreshold() {
            return criticalThreshold;
        }

        public void setCriticalThreshold(int criticalThreshold) {
            this.criticalThreshold = criticalThreshold;
        }

        public int getAlertThreshold() {
            return alertThreshold;
        }

        public void setAlertThreshold(int alertThreshold) {
            this.alertThreshold = alertThreshold;
        }

        public int getAutoCaseThreshold() {
            return autoCaseThreshold;
        }

        public void setAutoCaseThreshold(int autoCaseThreshold) {
            this.autoCaseThreshold = autoCaseThreshold;
        }
    }
}
