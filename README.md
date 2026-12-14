# FraudLens — Real-Time Financial Transaction Fraud Detection Platform

> **Experimental Monitoring Disclaimer:** FraudLens is an experimental transaction monitoring, explainable risk scoring, and fraud investigation platform. All risk verdicts (`MONITOR_ALLOW`, `STEP_UP_CHALLENGE`, `HOLD_FOR_REVIEW`, `BLOCK_RECOMMENDED`) and the optional Sandbox Payment Gateway are strictly **simulated monitoring recommendations** (`actualBankingAuthorization = false`) and do **not** perform real banking authorization or payment settlement.

## Architecture

```
Payment / Dataset / Simulator
        │
        ▼
┌─────────────────────────────────────────────────────────────────────────────┐
│                    Spring Boot Transaction Processing                       │
│  1. Ingestion API (/api/v1/transactions, /sandbox-gateway/authorize)        │
│  2. Transaction Validation (schema, idempotency, balance/account checks)    │
│  3. Graph & Rule Engine (velocity, geo, device, rings, mule fan-in, shadow) │
│  4. Explainable Risk Scoring (Rules + Calibrated scikit-learn ML + Z-Score) │
│  5. Alert Service + DLQ Telemetry + Case Resolution + Audit History         │
│  6. Spring Security JWT RBAC (ADMIN / ANALYST / VIEWER) + OpenAPI Swagger   │
└──────────────┬──────────────────────────────────┬───────────────────────────┘
               │                                  │
               ▼                                  ▼
   Kafka (+ .dlq) or In-Memory Bus        PostgreSQL (or H2) + Flyway
   + SSE Real-Time Stream                 Versioned Schema Migrations
               │
               ▼
   React + TypeScript Fraud Investigation Dashboard (Vite)
```

## Advanced Capabilities

- **Cross-Account Graph / Ring Rules**: Detects shared device/IP rings (`GRAPH_SHARED_DEV_RING`) and many-to-one mule collector fan-in (`GRAPH_MULE_FAN_IN`).
- **Trained ML Scoring + Feature Attribution**: `ml/train_fraud_model.py` trains a `scikit-learn` `LogisticRegression` + `StandardScaler` model on PaySim, Kaggle Card, and behavioral ATO features, exporting `backend/src/main/resources/models/fraud_ensemble_v1.json` for zero-latency JVM inference and additive log-odds explanations.
- **Shadow Rules & Threshold Calibration Sweep**: Rules can run in `shadowMode` (`0` live score impact) while dataset evaluations compute precision/recall/F1/FPR across cutoffs `30..90`.
- **RBAC Security & Audit Attribution**: JWT bearer authentication (`POST /api/v1/auth/login`) with demo roles:
  - `admin@fraudlens.io` / `Admin@123` (`ADMIN`) — full rule studio, shadow toggles, case resolution & freezes
  - `sophia.vance@fraudlens.io` / `Analyst@123` (`ANALYST`) — case triage, alert acknowledgment & account freezes
  - `viewer@fraudlens.io` / `Viewer@123` (`VIEWER`) — read-only monitoring
- **Flyway Migrations & Kafka DLQ**: Versioned schema in `backend/src/main/resources/db/migration/V1__init_schema.sql`, `fraudlens.alerts.created.dlq` dead-letter topic routing, and `alert_notification_logs`.
- **OpenAPI / Swagger UI**: Available at `/swagger-ui.html` (`/v3/api-docs`).

## Quickstart (Standalone Local Mode — H2 + Flyway + In-Memory Event Bus)

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
```powershell
cd frontend
npm.cmd run dev
```

## Full Stack Mode (PostgreSQL + Apache Kafka)

```powershell
docker compose up --build
```

## Verification Commands

```powershell
cd backend
.\mvnw.cmd test
```
```powershell
cd frontend
npm.cmd run build
```
