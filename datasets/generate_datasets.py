"""
FraudLens Synthetic Dataset Generator
Generates realistic PaySim-schema and Kaggle European Credit Card-schema CSV datasets
for offline benchmarking and live FraudLens dashboard upload testing.
"""
import csv
import math
import os
import random

OUT_DIR = os.path.dirname(os.path.abspath(__file__))


def generate_paysim_csv(filename: str, rows: int = 200, fraud_ratio: float = 0.15, seed: int = 42):
    rng = random.Random(seed)
    path = os.path.join(OUT_DIR, filename)
    headers = [
        "step", "type", "amount", "nameOrig", "oldbalanceOrg", "newbalanceOrig",
        "nameDest", "oldbalanceDest", "newbalanceDest", "isFraud", "isFlaggedFraud"
    ]
    with open(path, "w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow(headers)
        for i in range(1, rows + 1):
            step = (i // 8) + 1
            is_fraud = 1 if rng.random() < fraud_ratio else 0
            orig = f"C{1000000 + rng.randint(1, 999999)}"
            if is_fraud:
                tx_type = "TRANSFER" if i % 2 == 0 else "CASH_OUT"
                old_orig = round(rng.uniform(3500.0, 48000.0), 2)
                amount = old_orig
                new_orig = 0.0
                dest = f"C{9000000 + rng.randint(1, 99999)}"
                old_dest = 0.0
                new_dest = 0.0 if tx_type == "TRANSFER" else round(old_dest + amount, 2)
                is_flagged = 1 if amount > 200000 else 0
            else:
                tx_type = rng.choice(["PAYMENT", "CASH_IN", "DEBIT", "PAYMENT", "CASH_OUT"])
                old_orig = round(rng.uniform(2500.0, 35000.0), 2)
                amount = round(rng.uniform(15.0, min(650.0, old_orig * 0.2)), 2)
                new_orig = round(old_orig + amount if tx_type == "CASH_IN" else old_orig - amount, 2)
                dest_prefix = "M" if tx_type == "PAYMENT" else "C"
                dest = f"{dest_prefix}{2000000 + rng.randint(1, 999999)}"
                old_dest = round(rng.uniform(500.0, 15000.0), 2)
                new_dest = round(old_dest + amount, 2)
                is_flagged = 0
            writer.writerow([
                step, tx_type, f"{amount:.2f}", orig, f"{old_orig:.2f}", f"{new_orig:.2f}",
                dest, f"{old_dest:.2f}", f"{new_dest:.2f}", is_fraud, is_flagged
            ])
    return path


def generate_creditcard_csv(filename: str, rows: int = 200, fraud_ratio: float = 0.12, seed: int = 99):
    rng = random.Random(seed)
    path = os.path.join(OUT_DIR, filename)
    headers = ["Time"] + [f"V{k}" for k in range(1, 29)] + ["Amount", "Class"]
    with open(path, "w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow(headers)
        for i in range(rows):
            t = i * rng.randint(12, 65)
            is_fraud = 1 if rng.random() < fraud_ratio else 0
            v = [round(rng.gauss(0.0, 0.75), 4) for _ in range(28)]
            if is_fraud:
                # Authentic Kaggle European CC fraud PCA directions (strong negative V14/V17/V12/V10, positive V4/V11)
                v[3] = round(rng.uniform(3.2, 7.8), 4)    # V4
                v[9] = round(-rng.uniform(3.0, 7.5), 4)   # V10
                v[10] = round(rng.uniform(3.1, 6.9), 4)   # V11
                v[11] = round(-rng.uniform(3.8, 8.2), 4)  # V12
                v[13] = round(-rng.uniform(4.5, 10.5), 4) # V14
                v[16] = round(-rng.uniform(3.8, 9.2), 4)  # V17
                amount = round(rng.uniform(120.0, 2100.0), 2)
            else:
                amount = round(math.exp(rng.uniform(1.8, 5.2)), 2)
            writer.writerow([t] + v + [f"{amount:.2f}", is_fraud])
    return path


if __name__ == "__main__":
    p1 = generate_paysim_csv("paysim_synthetic_500.csv", rows=500)
    p2 = generate_creditcard_csv("creditcard_synthetic_500.csv", rows=500)
    print(f"Generated {p1}")
    print(f"Generated {p2}")
