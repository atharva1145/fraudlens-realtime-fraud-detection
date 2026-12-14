package com.fraudlens.dataset;

import java.util.List;

public record DatasetEvaluationResult(
        String datasetType,
        int evaluatedRows,
        int actualFraudCount,
        int predictedFraudCount,
        int truePositives,
        int falsePositives,
        int trueNegatives,
        int falseNegatives,
        double precision,
        double recall,
        double f1Score,
        double accuracy,
        double falsePositiveRate,
        double avgProcessingTimeMs,
        List<ThresholdPoint> thresholdSweep,
        List<EvaluatedSampleRow> sampleRows
) {
    public record ThresholdPoint(
            int threshold,
            int flaggedCount,
            double precision,
            double recall,
            double f1Score,
            double falsePositiveRate
    ) {
    }

    public record EvaluatedSampleRow(
            String transactionId,
            String account,
            double amount,
            int riskScore,
            String riskLevel,
            boolean predictedFraud,
            boolean actualFraud,
            String topExplanation
    ) {
    }
}
