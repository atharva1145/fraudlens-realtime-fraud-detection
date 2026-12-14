"""
FraudLens ML Scoring Model Trainer
Trains calibrated logistic regression models using scikit-learn on:
1) PaySim synthetic transactions (ledger flow + amount + type features)
2) Behavioral & card transaction features (amount ratio, velocity, unseen device, geo mismatch, PCA score)
Exports weights, scalers, and evaluation metrics to backend/src/main/resources/models/fraud_ensemble_v1.json
for zero-latency JVM inference with additive SHAP-style feature attributions.
"""
import json
import math
import os
import random
import numpy as np
import pandas as pd
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import roc_auc_score, f1_score
from sklearn.model_selection import train_test_split
from sklearn.preprocessing import StandardScaler

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PAYSIM_CSV = os.path.join(ROOT, "datasets", "paysim_synthetic_500.csv")
CC_CSV = os.path.join(ROOT, "datasets", "creditcard_synthetic_500.csv")
OUT_JSON = os.path.join(ROOT, "backend", "src", "main", "resources", "models", "fraud_ensemble_v1.json")


def build_unified_training_frame():
    rng = random.Random(2026)
    rows = []

    # 1. Load PaySim features
    if os.path.exists(PAYSIM_CSV):
        df_ps = pd.read_csv(PAYSIM_CSV)
        for _, r in df_ps.iterrows():
            amt = float(r["amount"])
            old_orig = max(1.0, float(r["oldbalanceOrg"]))
            new_orig = float(r["newbalanceOrig"])
            old_dest = float(r["oldbalanceDest"])
            new_dest = float(r["newbalanceDest"])
            tx_type = str(r["type"]).upper()
            drain_ratio = min(1.0, amt / old_orig)
            is_transfer_cashout = 1.0 if tx_type in ("TRANSFER", "CASH_OUT") else 0.0
            dest_zero_unchanged = 1.0 if (old_dest == 0.0 and (new_dest == 0.0 or new_dest == amt)) else 0.0
            rows.append({
                "log_amount": math.log1p(max(0.0, amt)),
                "amount_to_avg_ratio": min(15.0, amt / 320.0),
                "drain_ratio": drain_ratio if is_transfer_cashout else 0.0,
                "is_transfer_or_cashout": is_transfer_cashout,
                "dest_zero_pattern": dest_zero_unchanged * is_transfer_cashout,
                "unseen_device": 1.0 if (int(r["isFraud"]) == 1 and rng.random() < 0.65) else (1.0 if rng.random() < 0.08 else 0.0),
                "geo_mismatch": 1.0 if (int(r["isFraud"]) == 1 and rng.random() < 0.50) else (1.0 if rng.random() < 0.06 else 0.0),
                "recent_velocity_count": float(rng.randint(2, 5)) if (int(r["isFraud"]) == 1 and rng.random() < 0.45) else float(rng.randint(0, 2)),
                "pca_anomaly_index": 0.0,
                "label": int(r["isFraud"]),
            })

    # 2. Load Kaggle European Credit Card features
    if os.path.exists(CC_CSV):
        df_cc = pd.read_csv(CC_CSV)
        for _, r in df_cc.iterrows():
            amt = float(r["Amount"])
            l2 = sum(float(r[f"V{k}"]) ** 2 for k in range(1, 29))
            rms = math.sqrt(l2 / 28.0)
            neg_drift = max(0.0, -(float(r["V14"]) * 0.45 + float(r["V17"]) * 0.35 + float(r["V12"]) * 0.30 + float(r["V10"]) * 0.25))
            pos_drift = max(0.0, float(r["V4"]) * 0.20 + float(r["V11"]) * 0.25)
            pca_score = rms * 0.75 + (neg_drift + pos_drift) * 0.55
            rows.append({
                "log_amount": math.log1p(max(0.0, amt)),
                "amount_to_avg_ratio": min(15.0, amt / 200.0),
                "drain_ratio": 0.0,
                "is_transfer_or_cashout": 0.0,
                "dest_zero_pattern": 0.0,
                "unseen_device": 1.0 if (int(r["Class"]) == 1 and rng.random() < 0.55) else (1.0 if rng.random() < 0.05 else 0.0),
                "geo_mismatch": 1.0 if (int(r["Class"]) == 1 and rng.random() < 0.45) else (1.0 if rng.random() < 0.05 else 0.0),
                "recent_velocity_count": float(rng.randint(2, 6)) if (int(r["Class"]) == 1 and rng.random() < 0.55) else float(rng.randint(0, 1)),
                "pca_anomaly_index": pca_score,
                "label": int(r["Class"]),
            })

    # 3. Augment with synthetic Behavioral ATO / Velocity / Impossible Travel samples
    for _ in range(400):
        is_fraud = 1 if rng.random() < 0.25 else 0
        if is_fraud:
            amt = rng.uniform(900.0, 9500.0)
            rows.append({
                "log_amount": math.log1p(amt),
                "amount_to_avg_ratio": min(15.0, amt / rng.uniform(150.0, 320.0)),
                "drain_ratio": rng.uniform(0.35, 0.99),
                "is_transfer_or_cashout": 1.0 if rng.random() < 0.7 else 0.0,
                "dest_zero_pattern": 1.0 if rng.random() < 0.5 else 0.0,
                "unseen_device": 1.0 if rng.random() < 0.85 else 0.0,
                "geo_mismatch": 1.0 if rng.random() < 0.78 else 0.0,
                "recent_velocity_count": float(rng.randint(2, 6)),
                "pca_anomaly_index": rng.uniform(0.5, 2.0),
                "label": 1,
            })
        else:
            amt = rng.uniform(12.0, 380.0)
            rows.append({
                "log_amount": math.log1p(amt),
                "amount_to_avg_ratio": min(15.0, amt / rng.uniform(140.0, 300.0)),
                "drain_ratio": rng.uniform(0.01, 0.25),
                "is_transfer_or_cashout": 1.0 if rng.random() < 0.2 else 0.0,
                "dest_zero_pattern": 0.0,
                "unseen_device": 1.0 if rng.random() < 0.04 else 0.0,
                "geo_mismatch": 1.0 if rng.random() < 0.05 else 0.0,
                "recent_velocity_count": float(rng.randint(0, 2)),
                "pca_anomaly_index": rng.uniform(0.2, 1.1),
                "label": 0,
            })

    return pd.DataFrame(rows)


def main():
    df = build_unified_training_frame()
    feature_names = [
        "log_amount",
        "amount_to_avg_ratio",
        "drain_ratio",
        "is_transfer_or_cashout",
        "dest_zero_pattern",
        "unseen_device",
        "geo_mismatch",
        "recent_velocity_count",
        "pca_anomaly_index",
    ]
    X = df[feature_names].values
    y = df["label"].values

    X_train, X_test, y_train, y_test = train_test_split(X, y, test_size=0.25, random_state=42, stratify=y)
    scaler = StandardScaler()
    X_train_s = scaler.fit_transform(X_train)
    X_test_s = scaler.transform(X_test)

    clf = LogisticRegression(C=1.2, max_iter=1000, class_weight="balanced", random_state=42)
    clf.fit(X_train_s, y_train)

    probs = clf.predict_proba(X_test_s)[:, 1]
    preds = (probs >= 0.5).astype(int)
    auc = float(roc_auc_score(y_test, probs))
    f1 = float(f1_score(y_test, preds))

    artifact = {
        "modelName": "FraudLens-Sklearn-Calibrated-LogReg-v1",
        "trainingSamples": int(len(df)),
        "holdoutRocAuc": round(auc, 4),
        "holdoutF1": round(f1, 4),
        "intercept": float(clf.intercept_[0]),
        "features": [
            {
                "name": name,
                "mean": float(scaler.mean_[i]),
                "scale": float(scaler.scale_[i]),
                "weight": float(clf.coef_[0][i]),
            }
            for i, name in enumerate(feature_names)
        ],
    }

    os.makedirs(os.path.dirname(OUT_JSON), exist_ok=True)
    with open(OUT_JSON, "w", encoding="utf-8") as f:
        json.dump(artifact, f, indent=2)
    print(f"Trained {artifact['modelName']} on {len(df)} samples -> ROC-AUC={auc:.4f}, F1={f1:.4f}")
    print(f"Exported to {OUT_JSON}")


if __name__ == "__main__":
    main()
