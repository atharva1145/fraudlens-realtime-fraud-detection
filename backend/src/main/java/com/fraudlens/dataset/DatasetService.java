package com.fraudlens.dataset;

import com.fraudlens.account.Account;
import com.fraudlens.account.AccountRepository;
import com.fraudlens.account.KnownDevice;
import com.fraudlens.account.KnownDeviceRepository;
import com.fraudlens.config.GlobalExceptionHandler.DomainValidationException;
import com.fraudlens.dataset.DatasetEvaluationResult.EvaluatedSampleRow;
import com.fraudlens.dataset.DatasetEvaluationResult.ThresholdPoint;
import com.fraudlens.transaction.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
public class DatasetService {

    private final TransactionProcessingService processingService;
    private final AccountRepository accountRepository;
    private final KnownDeviceRepository deviceRepository;

    public DatasetService(
            TransactionProcessingService processingService,
            AccountRepository accountRepository,
            KnownDeviceRepository deviceRepository) {
        this.processingService = processingService;
        this.accountRepository = accountRepository;
        this.deviceRepository = deviceRepository;
    }

    public DatasetEvaluationResult evaluateBuiltin(String datasetType, int maxRows) {
        String normalized = datasetType == null ? "PAYSIM" : datasetType.trim().toUpperCase();
        String path = switch (normalized) {
            case "PAYSIM" -> "datasets/paysim_sample.csv";
            case "KAGGLE_CC", "CREDIT_CARD", "EUROPEAN_CC" -> "datasets/creditcard_sample.csv";
            default -> throw new DomainValidationException("Unsupported datasetType: " + datasetType + " (use PAYSIM or KAGGLE_CC)");
        };
        try (InputStream is = new ClassPathResource(path).getInputStream()) {
            return evaluateCsvStream(normalized.startsWith("PAYSIM") ? "PAYSIM" : "KAGGLE_CC", is, maxRows);
        } catch (IOException ex) {
            throw new DomainValidationException("Unable to read built-in dataset " + path + ": " + ex.getMessage());
        }
    }

    public DatasetEvaluationResult evaluateCsvStream(String datasetType, InputStream inputStream, int maxRows) throws IOException {
        String normalized = datasetType.trim().toUpperCase();
        int limit = maxRows > 0 ? Math.min(maxRows, 2000) : 250;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) {
                throw new DomainValidationException("CSV file is empty");
            }
            String[] headers = parseCsvRow(headerLine);
            Map<String, Integer> colIdx = new HashMap<>();
            for (int i = 0; i < headers.length; i++) {
                colIdx.put(headers[i].trim().replace("\"", ""), i);
            }

            boolean isPaySim = colIdx.containsKey("nameOrig") && colIdx.containsKey("oldbalanceOrg");
            boolean isKaggleCc = colIdx.containsKey("V1") && colIdx.containsKey("Amount") && colIdx.containsKey("Class");
            if (!isPaySim && !isKaggleCc) {
                if ("PAYSIM".equals(normalized)) {
                    throw new DomainValidationException("CSV does not match PaySim schema (requires step,type,amount,nameOrig,oldbalanceOrg,newbalanceOrig,nameDest,oldbalanceDest,newbalanceDest,isFraud)");
                }
                throw new DomainValidationException("CSV does not match Kaggle European Card schema (requires Time,V1..V28,Amount,Class)");
            }

            String effectiveType = isPaySim ? "PAYSIM" : "KAGGLE_CC";
            String batchTag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();

            int tp = 0, fp = 0, tn = 0, fn = 0;
            int evaluated = 0;
            long totalLatencyMs = 0;
            List<EvaluatedSampleRow> samples = new ArrayList<>();
            List<ScoreGroundTruth> allOutcomes = new ArrayList<>();
            Instant baseTime = Instant.now().minus(12, ChronoUnit.HOURS);

            String line;
            while ((line = reader.readLine()) != null && evaluated < limit) {
                if (line.isBlank()) {
                    continue;
                }
                String[] cols = parseCsvRow(line);
                TransactionIngestionRequest req = isPaySim
                        ? mapPaySimRow(cols, colIdx, batchTag, evaluated, baseTime)
                        : mapKaggleCcRow(cols, colIdx, batchTag, evaluated, baseTime);

                TransactionEvaluationResponse resp = processingService.ingestAndEvaluate(req);
                boolean actual = Boolean.TRUE.equals(req.groundTruthFraud());
                boolean predicted = resp.flagged();
                allOutcomes.add(new ScoreGroundTruth(resp.riskScore(), actual));

                if (actual && predicted) tp++;
                else if (!actual && predicted) fp++;
                else if (!actual && !predicted) tn++;
                else fn++;

                totalLatencyMs += resp.processingTimeMs();
                evaluated++;

                if (samples.size() < 25 || (actual && samples.size() < 40)) {
                    samples.add(new EvaluatedSampleRow(
                            resp.transactionId(),
                            resp.sourceAccount(),
                            resp.amount().doubleValue(),
                            resp.riskScore(),
                            resp.riskLevel().name(),
                            predicted,
                            actual,
                            resp.summaryExplanation()));
                }
            }

            double precision = (tp + fp) == 0 ? 0.0 : (double) tp / (tp + fp);
            double recall = (tp + fn) == 0 ? 0.0 : (double) tp / (tp + fn);
            double f1 = (precision + recall) == 0 ? 0.0 : 2.0 * precision * recall / (precision + recall);
            double accuracy = evaluated == 0 ? 0.0 : (double) (tp + tn) / evaluated;
            double fpr = (fp + tn) == 0 ? 0.0 : (double) fp / (fp + tn);
            double avgMs = evaluated == 0 ? 0.0 : (double) totalLatencyMs / evaluated;

            List<ThresholdPoint> sweep = computeThresholdSweep(allOutcomes);

            return new DatasetEvaluationResult(
                    effectiveType,
                    evaluated,
                    tp + fn,
                    tp + fp,
                    tp, fp, tn, fn,
                    round4(precision),
                    round4(recall),
                    round4(f1),
                    round4(accuracy),
                    round4(fpr),
                    round2(avgMs),
                    sweep,
                    samples);
        }
    }

    public List<TransactionEvaluationResponse> generateSyntheticBatch(String scenario, int count) {
        int clamped = Math.max(1, Math.min(count, 25));
        String mode = scenario == null ? "MIXED" : scenario.trim().toUpperCase();
        List<Account> demoAccounts = accountRepository.findAll().stream()
                .filter(a -> !a.isSyntheticProfile() && !"MERCHANT".equalsIgnoreCase(a.getAccountType()))
                .toList();

        List<TransactionEvaluationResponse> results = new ArrayList<>();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        for (int i = 0; i < clamped; i++) {
            String effectiveScenario = mode;
            if ("MIXED".equals(mode)) {
                int roll = rnd.nextInt(100);
                if (roll < 60) effectiveScenario = "NORMAL";
                else if (roll < 74) effectiveScenario = "DEVICE_TAKEOVER";
                else if (roll < 86) effectiveScenario = "VELOCITY_BURST";
                else if (roll < 94) effectiveScenario = "IMPOSSIBLE_TRAVEL";
                else effectiveScenario = "PAYSIM_DRAIN";
            }

            Account acc = demoAccounts.isEmpty()
                    ? null
                    : demoAccounts.get(rnd.nextInt(demoAccounts.size()));
            String accountNum = acc != null ? acc.getAccountNumber() : "ACC-DEMO-1001";
            String homeCountry = acc != null ? acc.getTypicalCountry() : "US";
            String trustedDevice = resolveTrustedDevice(accountNum);

            TransactionIngestionRequest req = switch (effectiveScenario) {
                case "DEVICE_TAKEOVER" -> new TransactionIngestionRequest(
                        null, null, accountNum, "MERCH-CRYPTO-99",
                        TransactionType.TRANSFER, Channel.WEB,
                        bd(2400 + rnd.nextDouble(4500)), "USD",
                        bd(12000), bd(6000), bd(0), bd(0),
                        "DEV-UNKNOWN-" + rnd.nextInt(1000, 9999),
                        "185.220.101." + rnd.nextInt(10, 240),
                        pickForeignCountry(homeCountry), "Offshore Exit Node",
                        "CRYPTO_EXCHANGE", "CoinBridge OTC", "SYNTHETIC",
                        null, Instant.now(), true, true);

                case "VELOCITY_BURST" -> new TransactionIngestionRequest(
                        null, null, accountNum, "MERCH-GIFT-" + rnd.nextInt(10, 99),
                        TransactionType.CARD_PURCHASE, Channel.MOBILE_APP,
                        bd(480 + rnd.nextDouble(650)), "USD",
                        null, null, null, null,
                        trustedDevice, "192.168.1." + rnd.nextInt(2, 250),
                        homeCountry, "Metro Hub",
                        "GIFT_CARDS", "InstantVoucher Express", "SYNTHETIC",
                        null, Instant.now(), true, true);

                case "IMPOSSIBLE_TRAVEL" -> new TransactionIngestionRequest(
                        null, null, accountNum, "MERCH-LUXURY-04",
                        TransactionType.CARD_PURCHASE, Channel.POS,
                        bd(1850 + rnd.nextDouble(2200)), "USD",
                        null, null, null, null,
                        "DEV-POS-" + rnd.nextInt(100, 999),
                        "91.198.174." + rnd.nextInt(1, 200),
                        i % 2 == 0 ? "GB" : "SG", "Cross-Border Terminal",
                        "WIRE_TRANSFER", "Global Remit Hub", "SYNTHETIC",
                        null, Instant.now(), true, true);

                case "PAYSIM_DRAIN" -> {
                    BigDecimal bal = bd(8500 + rnd.nextDouble(12000));
                    yield new TransactionIngestionRequest(
                            null, null, accountNum, "MULE-DEST-" + rnd.nextInt(100, 999),
                            TransactionType.TRANSFER, Channel.API,
                            bal, "USD",
                            bal, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            "DEV-SCRIPT-API", "45.83.220." + rnd.nextInt(1, 200),
                            homeCountry, "API Gateway",
                            "WIRE_TRANSFER", "P2P Drain Relay", "SYNTHETIC",
                            null, Instant.now(), true, true);
                }

                default -> new TransactionIngestionRequest(
                        null, null, accountNum, "MERCH-RETAIL-" + rnd.nextInt(1, 25),
                        TransactionType.PAYMENT, Channel.MOBILE_APP,
                        bd(25 + rnd.nextDouble(210)), "USD",
                        bd(14000), bd(13850), bd(4200), bd(4350),
                        trustedDevice, "172.56.10." + rnd.nextInt(1, 200),
                        homeCountry, "Home City",
                        "RETAIL_GROCERY", "FreshMart Express", "SYNTHETIC",
                        null, Instant.now(), false, true);
            };
            results.add(processingService.ingestAndEvaluate(req));
        }
        return results;
    }

    private TransactionIngestionRequest mapPaySimRow(
            String[] cols, Map<String, Integer> colIdx, String batchTag, int rowNum, Instant baseTime) {
        int step = parseInt(getCol(cols, colIdx, "step"), 1);
        String rawType = getCol(cols, colIdx, "type").toUpperCase();
        TransactionType type = switch (rawType) {
            case "TRANSFER" -> TransactionType.TRANSFER;
            case "CASH_OUT" -> TransactionType.CASH_OUT;
            case "CASH_IN" -> TransactionType.CASH_IN;
            case "DEBIT" -> TransactionType.DEBIT;
            default -> TransactionType.PAYMENT;
        };
        BigDecimal amount = parseDecimal(getCol(cols, colIdx, "amount"));
        String orig = "PS-" + batchTag + "-" + getCol(cols, colIdx, "nameOrig");
        String dest = "PS-" + batchTag + "-" + getCol(cols, colIdx, "nameDest");
        BigDecimal oldOrig = parseDecimal(getCol(cols, colIdx, "oldbalanceOrg"));
        BigDecimal newOrig = parseDecimal(getCol(cols, colIdx, "newbalanceOrig"));
        BigDecimal oldDest = parseDecimal(getCol(cols, colIdx, "oldbalanceDest"));
        BigDecimal newDest = parseDecimal(getCol(cols, colIdx, "newbalanceDest"));
        boolean isFraud = "1".equals(getCol(cols, colIdx, "isFraud").trim())
                || "true".equalsIgnoreCase(getCol(cols, colIdx, "isFraud").trim());

        return new TransactionIngestionRequest(
                "PS-" + batchTag + "-" + rowNum,
                null,
                orig,
                dest,
                type,
                Channel.API,
                amount.compareTo(BigDecimal.ZERO) > 0 ? amount : BigDecimal.ONE,
                "USD",
                oldOrig, newOrig, oldDest, newDest,
                "DEV-PAYSIM-" + Math.abs(orig.hashCode() % 500),
                "10.20." + (rowNum % 250) + ".15",
                "US",
                "PaySim Sim City",
                type == TransactionType.TRANSFER ? "WIRE_TRANSFER" : "MOBILE_MONEY",
                "PaySim Counterparty",
                "PAYSIM",
                null,
                baseTime.plus(step * 5L, ChronoUnit.MINUTES),
                isFraud,
                true);
    }

    private TransactionIngestionRequest mapKaggleCcRow(
            String[] cols, Map<String, Integer> colIdx, String batchTag, int rowNum, Instant baseTime) {
        double timeSec = parseDouble(getCol(cols, colIdx, "Time"), rowNum * 60.0);
        BigDecimal amount = parseDecimal(getCol(cols, colIdx, "Amount"));
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            amount = new BigDecimal("1.00");
        }
        boolean isFraud = "1".equals(getCol(cols, colIdx, "Class").trim())
                || "true".equalsIgnoreCase(getCol(cols, colIdx, "Class").trim());

        // Compute directional PCA fraud manifold score across V1..V28 (V14, V17, V12, V10, V4, V11 carry strongest signal)
        double v4 = parseDouble(getCol(cols, colIdx, "V4"), 0.0);
        double v10 = parseDouble(getCol(cols, colIdx, "V10"), 0.0);
        double v11 = parseDouble(getCol(cols, colIdx, "V11"), 0.0);
        double v12 = parseDouble(getCol(cols, colIdx, "V12"), 0.0);
        double v14 = parseDouble(getCol(cols, colIdx, "V14"), 0.0);
        double v17 = parseDouble(getCol(cols, colIdx, "V17"), 0.0);

        double l2Sum = 0.0;
        for (int k = 1; k <= 28; k++) {
            double vk = parseDouble(getCol(cols, colIdx, "V" + k), 0.0);
            l2Sum += vk * vk;
        }
        double rms = Math.sqrt(l2Sum / 28.0);
        double weightedNegativeDrift = Math.max(0.0, -(v14 * 0.45 + v17 * 0.35 + v12 * 0.30 + v10 * 0.25))
                + Math.max(0.0, (v4 * 0.20 + v11 * 0.25));
        double pcaScore = round2(rms * 0.75 + weightedNegativeDrift * 0.55);

        String cardAccount = "EU-CARD-" + batchTag + "-" + (rowNum % 25);
        return new TransactionIngestionRequest(
                "CC-" + batchTag + "-" + rowNum,
                null,
                cardAccount,
                "EU-MERCH-" + (rowNum % 12),
                TransactionType.CARD_PURCHASE,
                Channel.POS,
                amount,
                "EUR",
                null, null, null, null,
                "POS-EU-" + (rowNum % 40),
                "194.24." + (rowNum % 200) + ".42",
                "DE",
                "Eurozone Terminal",
                "CARD_MERCHANT",
                "European Merchant #" + (rowNum % 12),
                "KAGGLE_CC",
                pcaScore,
                baseTime.plus((long) timeSec, ChronoUnit.SECONDS),
                isFraud,
                true);
    }

    private String resolveTrustedDevice(String accountNumber) {
        List<KnownDevice> devices = deviceRepository.findByAccountNumberOrderByLastSeenAtDesc(accountNumber);
        return devices.stream().filter(KnownDevice::isTrusted).map(KnownDevice::getDeviceId)
                .findFirst().orElse("DEV-" + accountNumber + "-PRIMARY");
    }

    private String pickForeignCountry(String home) {
        List<String> foreign = List.of("NG", "RU", "GB", "SG", "BR");
        for (String c : foreign) {
            if (!c.equalsIgnoreCase(home)) {
                return c;
            }
        }
        return "GB";
    }

    private String getCol(String[] cols, Map<String, Integer> idx, String name) {
        Integer pos = idx.get(name);
        if (pos == null || pos < 0 || pos >= cols.length) {
            return "";
        }
        return cols[pos].trim().replace("\"", "");
    }

    private String[] parseCsvRow(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
            } else if (ch == ',' && !inQuotes) {
                out.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(ch);
            }
        }
        out.add(sb.toString());
        return out.toArray(String[]::new);
    }

    private BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private double parseDouble(String raw, double fallback) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private BigDecimal bd(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private List<ThresholdPoint> computeThresholdSweep(List<ScoreGroundTruth> outcomes) {
        int[] cutoffs = {30, 40, 50, 60, 70, 80, 90};
        List<ThresholdPoint> points = new ArrayList<>();
        for (int cutoff : cutoffs) {
            int tp = 0, fp = 0, tn = 0, fn = 0;
            for (ScoreGroundTruth o : outcomes) {
                boolean pred = o.score() >= cutoff;
                if (o.actual() && pred) tp++;
                else if (!o.actual() && pred) fp++;
                else if (!o.actual() && !pred) tn++;
                else fn++;
            }
            double p = (tp + fp) == 0 ? 0.0 : (double) tp / (tp + fp);
            double r = (tp + fn) == 0 ? 0.0 : (double) tp / (tp + fn);
            double f1 = (p + r) == 0 ? 0.0 : 2.0 * p * r / (p + r);
            double fpr = (fp + tn) == 0 ? 0.0 : (double) fp / (fp + tn);
            points.add(new ThresholdPoint(cutoff, tp + fp, round4(p), round4(r), round4(f1), round4(fpr)));
        }
        return points;
    }

    private record ScoreGroundTruth(int score, boolean actual) {
    }

    private double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
