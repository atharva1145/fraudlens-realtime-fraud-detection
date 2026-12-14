package com.fraudlens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fraudlens.account.AccountDtos.*;
import com.fraudlens.account.AccountStatus;
import com.fraudlens.account.RiskTier;
import com.fraudlens.account.UserRole;
import com.fraudlens.cases.CaseStatus;
import com.fraudlens.dataset.DatasetEvaluationResult;
import com.fraudlens.dataset.DatasetService;
import com.fraudlens.transaction.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class FraudLensIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DatasetService datasetService;

    private String loginAndGetToken(String email, String password) throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password));
        String resp = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(resp).get("accessToken").asString();
    }

    @Test
    void endToEndAccountTakeoverDetectionAlertCaseResolutionAndRbacAudit() throws Exception {
        String analystToken = loginAndGetToken("sophia.vance@fraudlens.io", "Analyst@123");
        String viewerToken = loginAndGetToken("viewer@fraudlens.io", "Viewer@123");
        String adminToken = loginAndGetToken("admin@fraudlens.io", "Admin@123");

        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String accNum = "ACC-TEST-" + suffix;

        // Viewer cannot create accounts or resolve cases (RBAC 403)
        CreateUserRequest userReq = new CreateUserRequest(
                "Test Customer", "cust." + suffix + "@fraudlens.test", "+1-555-0100", UserRole.CUSTOMER, "US", true);
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(userReq)))
                .andExpect(status().isForbidden());

        // 1. Analyst creates user & account + registers trusted device
        String userResp = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + analystToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(userReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String userId = objectMapper.readTree(userResp).get("userId").asString();

        CreateAccountRequest accReq = new CreateAccountRequest(
                accNum, userId, null, null, "CHECKING", "USD",
                new BigDecimal("15000.00"), new BigDecimal("150.00"), new BigDecimal("60.00"), "US", RiskTier.STANDARD);
        mockMvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + analystToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(accReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountNumber").value(accNum));

        RegisterDeviceRequest devReq = new RegisterDeviceRequest(
                "DEV-TRUSTED-" + suffix, "Primary Phone", "iOS", "10.0.0.5", "US", true, "TEST");
        mockMvc.perform(post("/api/v1/accounts/" + accNum + "/devices")
                        .header("Authorization", "Bearer " + analystToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(devReq)))
                .andExpect(status().isCreated());

        // 2. Normal baseline transaction -> MONITOR_ALLOW
        TransactionIngestionRequest normalTx = new TransactionIngestionRequest(
                "TX-NORM-" + suffix, null, accNum, "MERCH-COFFEE-1",
                TransactionType.PAYMENT, Channel.MOBILE_APP, new BigDecimal("42.50"), "USD",
                null, null, null, null, "DEV-TRUSTED-" + suffix, "10.0.0.5", "US", "Austin",
                "FOOD", "Bean Counter", "LIVE_API", null, Instant.now().minus(5, ChronoUnit.MINUTES), false, false);

        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(normalTx)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.flagged").value(false))
                .andExpect(jsonPath("$.verdict").value("MONITOR_ALLOW"))
                .andExpect(jsonPath("$.mlFraudProbability").isNumber())
                .andExpect(jsonPath("$.actualBankingAuthorization").value(false));

        // 3. Suspicious ATO transaction -> flagged + alert + case + ML attribution + shadow check
        TransactionIngestionRequest atoTx = new TransactionIngestionRequest(
                "TX-ATO-" + suffix, null, accNum, "MERCH-CRYPTO-99",
                TransactionType.TRANSFER, Channel.WEB, new BigDecimal("6500.00"), "USD",
                new BigDecimal("14957.50"), new BigDecimal("8457.50"), BigDecimal.ZERO, BigDecimal.ZERO,
                "DEV-UNKNOWN-" + suffix, "185.220.100.9", "RU", "Unknown",
                "CRYPTO_EXCHANGE", "Offshore Crypto", "LIVE_API", null, Instant.now(), true, false);

        String atoRespJson = mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(atoTx)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.flagged").value(true))
                .andExpect(jsonPath("$.monitoringMode").value("EXPERIMENTAL_MONITORING"))
                .andExpect(jsonPath("$.actualBankingAuthorization").value(false))
                .andExpect(jsonPath("$.shadowRules[0].ruleCode").value("SHADOW_AMT_2K"))
                .andReturn().getResponse().getContentAsString();

        JsonNode atoNode = objectMapper.readTree(atoRespJson);
        assertThat(atoNode.get("riskScore").asInt()).isGreaterThanOrEqualTo(60);
        assertThat(atoNode.get("mlFraudProbability").asDouble()).isGreaterThan(0.5);
        assertThat(atoNode.get("scoreContributions").size()).isGreaterThanOrEqualTo(3);
        String caseId = atoNode.get("caseId").asString();
        assertThat(caseId).startsWith("CASE-");

        // Analyst cannot toggle rules (requires ADMIN), Admin can
        mockMvc.perform(patch("/api/v1/rules/1/shadow")
                        .header("Authorization", "Bearer " + analystToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/rules/1/shadow")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        // restore shadow flag back to false
        mockMvc.perform(patch("/api/v1/rules/1/shadow")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // 4. Analyst resolves case as confirmed fraud and freezes account
        String casePatch = """
                {
                  "status": "RESOLVED_CONFIRMED_FRAUD",
                  "assignedTo": "sophia.vance@fraudlens.io",
                  "resolutionNotes": "Confirmed ATO from unrecognized device and impossible travel.",
                  "freezeAccount": true
                }
                """;
        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", "Bearer " + analystToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(casePatch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(CaseStatus.RESOLVED_CONFIRMED_FRAUD.name()));

        mockMvc.perform(get("/api/v1/accounts/" + accNum))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.status").value(AccountStatus.FROZEN.name()));

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("entityType", "CASE")
                        .param("entityId", caseId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].actor").value("sophia.vance@fraudlens.io"));

        mockMvc.perform(get("/api/v1/alerts/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThan(0)));
    }

    @Test
    void detectsCrossAccountGraphRingAndMuleFanIn() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        String sharedDevice = "DEV-RING-" + tag;
        String sharedIp = "198.51.100.77";
        String muleDest = "MULE-COLLECTOR-" + tag;

        for (int i = 1; i <= 3; i++) {
            TransactionIngestionRequest tx = new TransactionIngestionRequest(
                    "TX-RING-" + tag + "-" + i, null, "ACC-RING-" + tag + "-" + i, muleDest,
                    TransactionType.TRANSFER, Channel.API, new BigDecimal("650.00"), "USD",
                    null, null, null, null, sharedDevice, sharedIp, "US", "Miami",
                    "RETAIL", "P2P", "LIVE_API", null, Instant.now(), true, true);
            String resp = mockMvc.perform(post("/api/v1/transactions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(tx)))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            if (i == 3) {
                JsonNode node = objectMapper.readTree(resp);
                assertThat(node.get("flagged").asBoolean()).isTrue();
                String ruleCodes = node.get("triggeredRules").toString();
                assertThat(ruleCodes).contains("GRAPH_SHARED_DEV_RING");
                assertThat(ruleCodes).contains("GRAPH_MULE_FAN_IN");
            }
        }
    }

    @Test
    void rejectsInvalidAndDuplicateTransactions() throws Exception {
        String invalidJson = """
                {
                  "sourceAccount": "ACC-DEMO-1001",
                  "destinationAccount": "ACC-DEMO-1002",
                  "type": "TRANSFER",
                  "amount": -50.00,
                  "currency": "USD"
                }
                """;
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest());

        String selfTransferJson = """
                {
                  "sourceAccount": "ACC-DEMO-1001",
                  "destinationAccount": "ACC-DEMO-1001",
                  "type": "TRANSFER",
                  "amount": 50.00,
                  "currency": "USD"
                }
                """;
        mockMvc.perform(post("/api/v1/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(selfTransferJson))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void evaluatesBuiltinDatasetsWithThresholdSweepAndExposesTimeseriesAndOpenApi() throws Exception {
        DatasetEvaluationResult paySimResult = datasetService.evaluateBuiltin("PAYSIM", 80);
        assertThat(paySimResult.evaluatedRows()).isEqualTo(80);
        assertThat(paySimResult.truePositives()).isGreaterThan(0);
        assertThat(paySimResult.precision()).isGreaterThan(0.5);
        assertThat(paySimResult.recall()).isGreaterThan(0.5);
        assertThat(paySimResult.thresholdSweep()).hasSize(7);

        DatasetEvaluationResult ccResult = datasetService.evaluateBuiltin("KAGGLE_CC", 80);
        assertThat(ccResult.evaluatedRows()).isEqualTo(80);
        assertThat(ccResult.truePositives()).isGreaterThan(0);
        assertThat(ccResult.thresholdSweep()).hasSize(7);

        mockMvc.perform(get("/api/v1/dashboard/timeseries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThan(0)));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("FraudLens Real-Time Fraud Monitoring API"));
    }

    @Test
    void sandboxGatewayDistinguishesExperimentalMonitoringFromBankingAuth() throws Exception {
        String body = """
                {
                  "sourceAccount": "ACC-DEMO-1001",
                  "merchantAccount": "MERCH-SANDBOX-01",
                  "amount": 125.00,
                  "currency": "USD",
                  "deviceId": "DEV-IPHONE-AARAV",
                  "country": "US",
                  "merchantCategory": "RETAIL_GROCERY",
                  "merchantName": "Demo Checkout"
                }
                """;
        mockMvc.perform(post("/api/v1/sandbox-gateway/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actualBankingAuthorization").value(false))
                .andExpect(jsonPath("$.environment").value("EXPERIMENTAL_SANDBOX_GATEWAY"))
                .andExpect(jsonPath("$.fraudEvaluation.riskScore").isNumber());
    }
}
