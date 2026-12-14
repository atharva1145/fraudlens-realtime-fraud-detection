import { useEffect, useState } from 'react';
import { CreditCard, Database, Play, Radio, Square, Upload } from 'lucide-react';
import { api } from '../api';
import type { DatasetEvaluationResult, TransactionEvaluationResponse } from '../types';
import { scoreColor } from './OverviewTab';

interface Props {
  onDataMutated: () => void;
}

export function SimulatorDatasetTab({ onDataMutated }: Props) {
  const [scenario, setScenario] = useState('MIXED');
  const [count, setCount] = useState(6);
  const [streaming, setStreaming] = useState(false);
  const [simResults, setSimResults] = useState<TransactionEvaluationResponse[]>([]);

  const [datasetType, setDatasetType] = useState('PAYSIM');
  const [evalResult, setEvalResult] = useState<DatasetEvaluationResult | null>(null);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);

  // Sandbox Gateway
  const [sbxAccount, setSbxAccount] = useState('ACC-DEMO-1001');
  const [sbxAmount, setSbxAmount] = useState('4200');
  const [sbxDevice, setSbxDevice] = useState('DEV-NEW-SANDBOX-9');
  const [sbxCountry, setSbxCountry] = useState('GB');
  const [sbxMcc, setSbxMcc] = useState('CRYPTO_EXCHANGE');
  const [sbxResult, setSbxResult] = useState<{
    sandboxAuthorizationCode: string;
    actualBankingAuthorization: boolean;
    environment: string;
    disclaimer: string;
    fraudEvaluation: TransactionEvaluationResponse;
  } | null>(null);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const runBatch = async (sc = scenario, n = count) => {
    setBusy(true);
    setError(null);
    try {
      const res = await api.generateSynthetic(sc, n);
      setSimResults((prev) => [...res, ...prev].slice(0, 20));
      onDataMutated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Simulator run failed');
    } finally {
      setBusy(false);
    }
  };

  useEffect(() => {
    if (!streaming) return;
    const id = window.setInterval(() => {
      void api.generateSynthetic('MIXED', 2).then((res) => {
        setSimResults((prev) => [...res, ...prev].slice(0, 20));
        onDataMutated();
      });
    }, 3000);
    return () => window.clearInterval(id);
  }, [streaming, onDataMutated]);

  const runBuiltinDataset = async (type: string) => {
    setBusy(true);
    setError(null);
    try {
      const res = await api.evaluateBuiltinDataset(type, 100);
      setEvalResult(res);
      onDataMutated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Dataset evaluation failed');
    } finally {
      setBusy(false);
    }
  };

  const runUploadedDataset = async () => {
    if (!selectedFile) return;
    setBusy(true);
    setError(null);
    try {
      const res = await api.evaluateUploadedDataset(datasetType, selectedFile, 500);
      setEvalResult(res);
      onDataMutated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'CSV upload evaluation failed');
    } finally {
      setBusy(false);
    }
  };

  const runSandboxGateway = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await api.sandboxAuthorize({
        sourceAccount: sbxAccount,
        merchantAccount: 'MERCH-SANDBOX-01',
        amount: Number(sbxAmount),
        currency: 'USD',
        deviceId: sbxDevice,
        country: sbxCountry,
        city: 'Sandbox City',
        merchantCategory: sbxMcc,
        merchantName: 'Sandbox Demo Storefront',
      });
      setSbxResult(res);
      onDataMutated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Sandbox payment evaluation failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div>
      {error && <div className="error-box">{error}</div>}

      <div className="grid-2">
        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">
              <Radio size={16} color="#10b981" />
              Synthetic Live Transaction Generator
            </h3>
            <button
              className={`btn ${streaming ? 'btn-danger' : 'btn-success'}`}
              onClick={() => setStreaming((s) => !s)}
            >
              {streaming ? (
                <>
                  <Square size={13} /> Stop Live Stream
                </>
              ) : (
                <>
                  <Play size={13} /> Start 3s Live Stream
                </>
              )}
            </button>
          </div>
          <p className="kpi-sub" style={{ marginBottom: 12 }}>
            Inject simulated normal payments or targeted attack patterns directly into the FraudLens ingestion pipeline.
          </p>
          <div className="form-grid" style={{ marginBottom: 12 }}>
            <div className="field">
              <label>Scenario Pattern</label>
              <select className="select" value={scenario} onChange={(e) => setScenario(e.target.value)}>
                <option value="MIXED">MIXED (Realistic 60/40 Traffic)</option>
                <option value="DEVICE_TAKEOVER">DEVICE_TAKEOVER (ATO + Crypto)</option>
                <option value="VELOCITY_BURST">VELOCITY_BURST (Rapid Gift Cards)</option>
                <option value="IMPOSSIBLE_TRAVEL">IMPOSSIBLE_TRAVEL (Cross-Border)</option>
                <option value="PAYSIM_DRAIN">PAYSIM_DRAIN (Mule Balance Drain)</option>
                <option value="NORMAL">NORMAL (Baseline Legitimate)</option>
              </select>
            </div>
            <div className="field">
              <label>Batch Size</label>
              <input
                className="input"
                type="number"
                min={1}
                max={25}
                value={count}
                onChange={(e) => setCount(Number(e.target.value))}
              />
            </div>
            <div className="field" style={{ justifyContent: 'flex-end' }}>
              <button className="btn btn-primary" disabled={busy} onClick={() => runBatch()}>
                <Play size={13} /> Inject Synthetic Batch
              </button>
            </div>
          </div>

          <div style={{ maxHeight: 240, overflowY: 'auto' }}>
            {simResults.map((r) => (
              <div className="factor-card" key={r.transactionId} style={{ padding: 10 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span className="mono" style={{ fontSize: 12 }}>
                    {r.transactionId} · {r.sourceAccount} (${r.amount})
                  </span>
                  <span className={`badge badge-${r.verdict}`}>
                    {r.riskScore}/100 · {r.verdict}
                  </span>
                </div>
                <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>{r.summaryExplanation}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">
              <CreditCard size={16} color="#38bdf8" />
              Optional Sandbox Payment Gateway
            </h3>
            <span className="badge badge-MEDIUM">SIMULATED PRE-AUTH</span>
          </div>
          <p className="kpi-sub" style={{ marginBottom: 12 }}>
            Demonstrates checkout pre-authorization scoring. Returns experimental monitoring verdicts only (no real banking or card-network settlement).
          </p>
          <form onSubmit={runSandboxGateway}>
            <div className="form-grid" style={{ marginBottom: 12 }}>
              <div className="field">
                <label>Source Account</label>
                <input className="input" value={sbxAccount} onChange={(e) => setSbxAccount(e.target.value)} />
              </div>
              <div className="field">
                <label>Amount (USD)</label>
                <input className="input" type="number" value={sbxAmount} onChange={(e) => setSbxAmount(e.target.value)} />
              </div>
              <div className="field">
                <label>Device Fingerprint</label>
                <input className="input" value={sbxDevice} onChange={(e) => setSbxDevice(e.target.value)} />
              </div>
              <div className="field">
                <label>Country Code</label>
                <input className="input" maxLength={3} value={sbxCountry} onChange={(e) => setSbxCountry(e.target.value.toUpperCase())} />
              </div>
              <div className="field">
                <label>Merchant Category</label>
                <select className="select" value={sbxMcc} onChange={(e) => setSbxMcc(e.target.value)}>
                  <option value="RETAIL_GROCERY">RETAIL_GROCERY</option>
                  <option value="CRYPTO_EXCHANGE">CRYPTO_EXCHANGE</option>
                  <option value="WIRE_TRANSFER">WIRE_TRANSFER</option>
                  <option value="GIFT_CARDS">GIFT_CARDS</option>
                  <option value="TRAVEL">TRAVEL</option>
                </select>
              </div>
              <div className="field" style={{ justifyContent: 'flex-end' }}>
                <button className="btn btn-primary" type="submit" disabled={busy}>
                  Evaluate Sandbox Checkout
                </button>
              </div>
            </div>
          </form>

          {sbxResult && (
            <div className="factor-card" style={{ borderColor: scoreColor(sbxResult.fraudEvaluation.riskScore) }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
                <strong>{sbxResult.sandboxAuthorizationCode}</strong>
                <span className="mono" style={{ fontWeight: 700, color: scoreColor(sbxResult.fraudEvaluation.riskScore) }}>
                  Score {sbxResult.fraudEvaluation.riskScore}/100
                </span>
              </div>
              <div style={{ fontSize: 12, color: '#cbd5e1', marginBottom: 6 }}>
                {sbxResult.fraudEvaluation.summaryExplanation}
              </div>
              <div style={{ fontSize: 11, color: '#fde68a' }}>
                actualBankingAuthorization: {String(sbxResult.actualBankingAuthorization)} · {sbxResult.environment}
              </div>
            </div>
          )}
        </div>
      </div>

      <div className="panel">
        <div className="panel-header">
          <h3 className="panel-title">
            <Database size={16} color="#38bdf8" />
            Historical Dataset Benchmark Lab (PaySim &amp; Kaggle European Credit Card)
          </h3>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <button className="btn btn-primary" disabled={busy} onClick={() => runBuiltinDataset('PAYSIM')}>
              Run Built-in PaySim Evaluation
            </button>
            <button className="btn btn-primary" disabled={busy} onClick={() => runBuiltinDataset('KAGGLE_CC')}>
              Run Built-in Kaggle Card Evaluation
            </button>
          </div>
        </div>

        <div style={{ display: 'flex', gap: 10, alignItems: 'center', marginBottom: 16, flexWrap: 'wrap' }}>
          <select className="select" value={datasetType} onChange={(e) => setDatasetType(e.target.value)}>
            <option value="PAYSIM">PaySim Mobile Money CSV</option>
            <option value="KAGGLE_CC">Kaggle European Credit Card CSV (Time,V1..V28,Amount,Class)</option>
          </select>
          <input
            type="file"
            accept=".csv"
            className="input"
            onChange={(e) => setSelectedFile(e.target.files?.[0] || null)}
          />
          <button className="btn" disabled={busy || !selectedFile} onClick={runUploadedDataset}>
            <Upload size={14} /> Upload &amp; Evaluate CSV
          </button>
        </div>

        {evalResult && (
          <div>
            <div className="kpi-grid" style={{ marginBottom: 14 }}>
              <div className="kpi-card">
                <div className="kpi-label">Dataset / Rows</div>
                <div className="kpi-value">{evalResult.evaluatedRows}</div>
                <div className="kpi-sub">{evalResult.datasetType} · {evalResult.avgProcessingTimeMs} ms/tx</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-label">Precision</div>
                <div className="kpi-value" style={{ color: '#38bdf8' }}>{(evalResult.precision * 100).toFixed(1)}%</div>
                <div className="kpi-sub">Flagged {evalResult.predictedFraudCount} vs {evalResult.actualFraudCount} actual</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-label">Recall (Detection Rate)</div>
                <div className="kpi-value" style={{ color: '#10b981' }}>{(evalResult.recall * 100).toFixed(1)}%</div>
                <div className="kpi-sub">FPR: {(evalResult.falsePositiveRate * 100).toFixed(2)}%</div>
              </div>
              <div className="kpi-card">
                <div className="kpi-label">F1 Score / Accuracy</div>
                <div className="kpi-value">{(evalResult.f1Score * 100).toFixed(1)}%</div>
                <div className="kpi-sub">Accuracy: {(evalResult.accuracy * 100).toFixed(1)}%</div>
              </div>
            </div>

            {evalResult.thresholdSweep?.length > 0 && (
              <div className="factor-card" style={{ marginBottom: 16 }}>
                <div style={{ fontSize: 12, fontWeight: 600, color: '#94a3b8', marginBottom: 8, textTransform: 'uppercase' }}>
                  Threshold Calibration Sweep (Cutoff 30 → 90)
                </div>
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Cutoff Score</th>
                        <th>Flagged</th>
                        <th>Precision</th>
                        <th>Recall</th>
                        <th>F1 Score</th>
                        <th>False Positive Rate</th>
                      </tr>
                    </thead>
                    <tbody>
                      {evalResult.thresholdSweep.map((pt) => (
                        <tr key={pt.threshold} className={pt.threshold === 60 ? 'selected-row' : ''}>
                          <td className="mono" style={{ fontWeight: 600 }}>
                            &ge; {pt.threshold} {pt.threshold === 60 ? '(Active)' : ''}
                          </td>
                          <td className="mono">{pt.flaggedCount}</td>
                          <td className="mono">{(pt.precision * 100).toFixed(1)}%</td>
                          <td className="mono">{(pt.recall * 100).toFixed(1)}%</td>
                          <td className="mono" style={{ color: '#10b981', fontWeight: 600 }}>{(pt.f1Score * 100).toFixed(1)}%</td>
                          <td className="mono">{(pt.falsePositiveRate * 100).toFixed(2)}%</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            )}

            <div className="grid-asymmetric">
              <div className="table-wrap" style={{ maxHeight: 280, overflowY: 'auto' }}>
                <table>
                  <thead>
                    <tr>
                      <th>Row Tx</th>
                      <th>Amount</th>
                      <th>Score</th>
                      <th>Predicted</th>
                      <th>Ground Truth</th>
                      <th>Top Driver</th>
                    </tr>
                  </thead>
                  <tbody>
                    {evalResult.sampleRows.map((row) => (
                      <tr key={row.transactionId}>
                        <td className="mono" style={{ fontSize: 11 }}>{row.transactionId}</td>
                        <td className="mono">${row.amount.toFixed(2)}</td>
                        <td className="mono" style={{ fontWeight: 700, color: scoreColor(row.riskScore) }}>{row.riskScore}</td>
                        <td>
                          <span className={`badge ${row.predictedFraud ? 'badge-HIGH' : 'badge-LOW'}`}>
                            {row.predictedFraud ? 'FRAUD' : 'NORMAL'}
                          </span>
                        </td>
                        <td>
                          <span className={`badge ${row.actualFraud ? 'badge-CRITICAL' : 'badge-LOW'}`}>
                            {row.actualFraud ? 'FRAUD (1)' : 'LEGIT (0)'}
                          </span>
                        </td>
                        <td style={{ fontSize: 11, color: '#cbd5e1' }}>{row.topExplanation}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <div>
                <h4 style={{ fontSize: 12, color: '#94a3b8', textTransform: 'uppercase', marginTop: 0 }}>
                  Confusion Matrix
                </h4>
                <div className="confusion-grid">
                  <div className="cm-cell" style={{ borderColor: 'rgba(16,185,129,0.4)' }}>
                    <span style={{ fontSize: 11, color: '#6ee7b7' }}>True Positives (TP)</span>
                    <strong>{evalResult.truePositives}</strong>
                  </div>
                  <div className="cm-cell" style={{ borderColor: 'rgba(245,158,11,0.4)' }}>
                    <span style={{ fontSize: 11, color: '#fbbf24' }}>False Positives (FP)</span>
                    <strong>{evalResult.falsePositives}</strong>
                  </div>
                  <div className="cm-cell" style={{ borderColor: 'rgba(239,68,68,0.4)' }}>
                    <span style={{ fontSize: 11, color: '#fca5a5' }}>False Negatives (FN)</span>
                    <strong>{evalResult.falseNegatives}</strong>
                  </div>
                  <div className="cm-cell" style={{ borderColor: 'rgba(56,189,248,0.4)' }}>
                    <span style={{ fontSize: 11, color: '#7dd3fc' }}>True Negatives (TN)</span>
                    <strong>{evalResult.trueNegatives}</strong>
                  </div>
                </div>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
