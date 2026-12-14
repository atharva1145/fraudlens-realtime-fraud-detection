import { useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Clock,
  Eye,
  FileWarning,
  Search,
  ShieldAlert,
  ShieldCheck,
  TrendingUp,
  X,
} from 'lucide-react';
import type {
  DashboardSummary,
  RiskLevel,
  ScoreContribution,
  TimeseriesPoint,
  TransactionRecord,
} from '../types';

interface Props {
  summary: DashboardSummary | null;
  timeseries: TimeseriesPoint[];
  transactions: TransactionRecord[];
  onRefresh: () => void;
}

export function scoreColor(score: number): string {
  if (score >= 82) return '#f43f5e';
  if (score >= 60) return '#ef4444';
  if (score >= 35) return '#f59e0b';
  return '#10b981';
}

export function OverviewTab({ summary, timeseries, transactions, onRefresh }: Props) {
  const [flaggedOnly, setFlaggedOnly] = useState(false);
  const [search, setSearch] = useState('');
  const [selectedTx, setSelectedTx] = useState<TransactionRecord | null>(null);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return transactions.filter((tx) => {
      if (flaggedOnly && !tx.flagged) return false;
      if (!q) return true;
      return (
        tx.transactionId.toLowerCase().includes(q) ||
        tx.sourceAccount.toLowerCase().includes(q) ||
        tx.destinationAccount.toLowerCase().includes(q) ||
        (tx.country || '').toLowerCase().includes(q) ||
        (tx.triggeredRulesSummary || '').toLowerCase().includes(q)
      );
    });
  }, [transactions, flaggedOnly, search]);

  const parsedExplanation = useMemo(() => {
    if (!selectedTx?.explanationJson) return null;
    try {
      return JSON.parse(selectedTx.explanationJson) as {
        summary?: string;
        mlFraudProbability?: number;
        contributions?: ScoreContribution[];
      };
    } catch {
      return null;
    }
  }, [selectedTx]);

  const riskLevels: RiskLevel[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
  const totalDist = summary
    ? Math.max(
        1,
        Object.values(summary.riskDistribution || {}).reduce((acc, v) => acc + v, 0),
      )
    : 1;

  const maxBucketTotal = Math.max(1, ...timeseries.map((p) => p.totalCount));

  return (
    <div>
      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-label">
            <span>Evaluated Transactions</span>
            <Activity size={16} color="#38bdf8" />
          </div>
          <div className="kpi-value">{summary?.totalTransactions ?? '—'}</div>
          <div className="kpi-sub">
            Avg latency: {summary?.averageProcessingMs ?? 0} ms
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-label">
            <span>Suspicious Flagged</span>
            <ShieldAlert size={16} color="#f43f5e" />
          </div>
          <div className="kpi-value" style={{ color: '#fb7185' }}>
            {summary?.flaggedTransactions ?? '—'}
          </div>
          <div className="kpi-sub">
            {summary?.flaggedRatePercent ?? 0}% flagged rate · Avg score {summary?.averageRiskScore ?? 0}
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-label">
            <span>Open Alerts</span>
            <AlertTriangle size={16} color="#f59e0b" />
          </div>
          <div className="kpi-value" style={{ color: '#fbbf24' }}>
            {summary?.openAlerts ?? '—'}
          </div>
          <div className="kpi-sub">Active real-time alert queue</div>
        </div>

        <div className="kpi-card">
          <div className="kpi-label">
            <span>Investigation Cases</span>
            <FileWarning size={16} color="#ef4444" />
          </div>
          <div className="kpi-value">{summary?.openCases ?? '—'}</div>
          <div className="kpi-sub">
            {summary?.frozenAccounts ?? 0} frozen accounts / {summary?.totalAccounts ?? 0} total
          </div>
        </div>

        <div className="kpi-card">
          <div className="kpi-label">
            <span>Active Rules + ML</span>
            <ShieldCheck size={16} color="#10b981" />
          </div>
          <div className="kpi-value">{summary?.activeRules ?? '—'}</div>
          <div className="kpi-sub">Rules + graph rings + calibrated ML</div>
        </div>
      </div>

      <div className="panel" style={{ marginBottom: 20 }}>
        <div className="panel-header">
          <h3 className="panel-title">
            <TrendingUp size={16} color="#38bdf8" />
            Throughput &amp; Flagged Volume Timeline (5-Minute UTC Buckets)
          </h3>
          <span className="kpi-sub">Blue: Total Tx · Rose: Flagged · Label: Avg Risk Score</span>
        </div>
        {timeseries.length > 0 ? (
          <div style={{ display: 'flex', alignItems: 'flex-end', gap: 10, height: 145, paddingTop: 18, overflowX: 'auto' }}>
            {timeseries.map((pt) => {
              const totalHeight = Math.max(10, Math.round((pt.totalCount / maxBucketTotal) * 90));
              const flaggedHeight = pt.totalCount > 0 ? Math.round((pt.flaggedCount / pt.totalCount) * totalHeight) : 0;
              return (
                <div
                  key={pt.bucketUtc}
                  style={{ flex: '1 0 54px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 5 }}
                >
                  <span className="mono" style={{ fontSize: 10, color: scoreColor(pt.avgRiskScore) }}>
                    {Math.round(pt.avgRiskScore)}
                  </span>
                  <div
                    title={`${pt.bucketUtc} UTC: ${pt.totalCount} total, ${pt.flaggedCount} flagged, avg score ${pt.avgRiskScore}`}
                    style={{
                      width: '100%',
                      maxWidth: 42,
                      height: totalHeight,
                      background: 'rgba(56, 189, 248, 0.35)',
                      border: '1px solid rgba(56, 189, 248, 0.5)',
                      borderRadius: 6,
                      display: 'flex',
                      flexDirection: 'column',
                      justifyContent: 'flex-end',
                      overflow: 'hidden',
                    }}
                  >
                    {flaggedHeight > 0 && (
                      <div style={{ height: flaggedHeight, background: '#f43f5e', width: '100%' }} />
                    )}
                  </div>
                  <span className="mono" style={{ fontSize: 10, color: '#94a3b8' }}>
                    {pt.bucketUtc}
                  </span>
                </div>
              );
            })}
          </div>
        ) : (
          <div className="kpi-sub">No timeline buckets recorded yet.</div>
        )}
      </div>

      <div className="grid-2">
        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">Risk Score Distribution</h3>
            <span className="kpi-sub">0–100 Calibrated Scale</span>
          </div>
          {riskLevels.map((lvl) => {
            const count = summary?.riskDistribution?.[lvl] ?? 0;
            const pct = Math.round((count / totalDist) * 100);
            const color =
              lvl === 'CRITICAL'
                ? '#f43f5e'
                : lvl === 'HIGH'
                  ? '#ef4444'
                  : lvl === 'MEDIUM'
                    ? '#f59e0b'
                    : '#10b981';
            return (
              <div className="dist-row" key={lvl}>
                <span className="dist-label">{lvl}</span>
                <div className="dist-track">
                  <div className="dist-fill" style={{ width: `${pct}%`, background: color }} />
                </div>
                <span className="mono" style={{ width: 64, textAlign: 'right' }}>
                  {count} ({pct}%)
                </span>
              </div>
            );
          })}
        </div>

        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">Recent Channel Mix &amp; Transport</h3>
            <span className="pill">{summary?.eventTransport ?? 'IN_MEMORY_EVENT_BUS'}</span>
          </div>
          {Object.entries(summary?.channelBreakdown || {}).map(([channel, count]) => {
            const pct = Math.round((count / Math.max(1, transactions.length)) * 100);
            return (
              <div className="dist-row" key={channel}>
                <span className="dist-label" style={{ width: 135 }}>
                  {channel}
                </span>
                <div className="dist-track">
                  <div
                    className="dist-fill"
                    style={{ width: `${pct}%`, background: '#38bdf8' }}
                  />
                </div>
                <span className="mono" style={{ width: 52, textAlign: 'right' }}>
                  {count}
                </span>
              </div>
            );
          })}
          {Object.keys(summary?.channelBreakdown || {}).length === 0 && (
            <div className="kpi-sub">No recent channel traffic recorded yet.</div>
          )}
        </div>
      </div>

      <div className="panel">
        <div className="panel-header">
          <h3 className="panel-title">
            <Clock size={16} color="#38bdf8" />
            Live Transaction Stream &amp; Explainable Risk Feed
          </h3>
          <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
            <div style={{ position: 'relative' }}>
              <Search
                size={14}
                style={{ position: 'absolute', left: 10, top: 10, color: '#64748b' }}
              />
              <input
                className="input"
                style={{ paddingLeft: 30, width: 240 }}
                placeholder="Search tx, account, country, rule..."
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </div>
            <button
              className={`btn ${flaggedOnly ? 'btn-danger' : ''}`}
              onClick={() => setFlaggedOnly((v) => !v)}
            >
              {flaggedOnly ? 'Showing Flagged Only' : 'Filter: Flagged Only'}
            </button>
            <button className="btn" onClick={onRefresh}>
              Refresh
            </button>
          </div>
        </div>

        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Tx ID</th>
                <th>Account</th>
                <th>Type / Channel</th>
                <th>Amount</th>
                <th>Geo / Device</th>
                <th>Risk / ML p</th>
                <th>Verdict</th>
                <th>Triggered Signals</th>
                <th>Inspect</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((tx) => (
                <tr
                  key={tx.transactionId}
                  className={`clickable ${selectedTx?.transactionId === tx.transactionId ? 'selected-row' : ''}`}
                  onClick={() => setSelectedTx(tx)}
                >
                  <td className="mono" style={{ fontSize: 12 }}>
                    {tx.transactionId}
                    <div style={{ fontSize: 10, color: '#64748b' }}>{tx.datasetSource}</div>
                  </td>
                  <td className="mono" style={{ fontSize: 12 }}>
                    {tx.sourceAccount}
                    <div style={{ fontSize: 11, color: '#64748b' }}>→ {tx.destinationAccount}</div>
                  </td>
                  <td>
                    <div>{tx.type}</div>
                    <div style={{ fontSize: 11, color: '#94a3b8' }}>{tx.channel}</div>
                  </td>
                  <td className="mono" style={{ fontWeight: 600 }}>
                    {tx.currency} {Number(tx.amount).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                  </td>
                  <td style={{ fontSize: 12 }}>
                    <div>{tx.country || '—'} {tx.city ? `· ${tx.city}` : ''}</div>
                    <div className="mono" style={{ fontSize: 11, color: '#64748b' }}>
                      {tx.deviceId || 'No device ID'}
                    </div>
                  </td>
                  <td>
                    <div>
                      <span className="score-bar-track">
                        <span
                          className="score-bar-fill"
                          style={{
                            width: `${tx.riskScore}%`,
                            background: scoreColor(tx.riskScore),
                          }}
                        />
                      </span>
                      <strong className="mono">{tx.riskScore}</strong>
                    </div>
                    {tx.mlFraudProbability != null && (
                      <div className="mono" style={{ fontSize: 10, color: '#94a3b8' }}>
                        ML p={(tx.mlFraudProbability * 100).toFixed(0)}%
                      </div>
                    )}
                  </td>
                  <td>
                    <span className={`badge badge-${tx.verdict}`}>{tx.verdict}</span>
                  </td>
                  <td style={{ maxWidth: 230, fontSize: 12, color: '#cbd5e1' }}>
                    {tx.triggeredRulesSummary === 'NONE' ? (
                      <span style={{ color: '#64748b' }}>Baseline normal</span>
                    ) : (
                      tx.triggeredRulesSummary
                    )}
                    {tx.shadowRulesSummary && tx.shadowRulesSummary !== 'NONE' && (
                      <div style={{ fontSize: 10, color: '#fbbf24' }}>Shadow: {tx.shadowRulesSummary}</div>
                    )}
                  </td>
                  <td>
                    <button
                      className="btn"
                      onClick={(e) => {
                        e.stopPropagation();
                        setSelectedTx(tx);
                      }}
                    >
                      <Eye size={13} /> Explain
                    </button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr>
                  <td colSpan={9} style={{ textAlign: 'center', color: '#64748b', padding: 28 }}>
                    No transactions match current filters.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {selectedTx && (
        <div className="drawer-overlay" onClick={() => setSelectedTx(null)}>
          <div className="drawer" onClick={(e) => e.stopPropagation()}>
            <div className="panel-header">
              <div>
                <h3 className="panel-title">Explainable Risk Assessment</h3>
                <div className="mono" style={{ fontSize: 12, color: '#94a3b8', marginTop: 4 }}>
                  {selectedTx.transactionId} · {selectedTx.processingTimeMs} ms
                </div>
              </div>
              <button className="btn" onClick={() => setSelectedTx(null)}>
                <X size={15} /> Close
              </button>
            </div>

            <div className="factor-card" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div style={{ fontSize: 12, color: '#94a3b8' }}>Composite Risk Score</div>
                <div style={{ fontSize: 32, fontWeight: 700, color: scoreColor(selectedTx.riskScore) }}>
                  {selectedTx.riskScore} <span style={{ fontSize: 15, color: '#64748b' }}>/ 100</span>
                </div>
                {selectedTx.mlFraudProbability != null && (
                  <div className="mono" style={{ fontSize: 11, color: '#7dd3fc' }}>
                    Calibrated ML Fraud Prob: {(selectedTx.mlFraudProbability * 100).toFixed(1)}%
                  </div>
                )}
              </div>
              <div style={{ textAlign: 'right' }}>
                <div style={{ marginBottom: 6 }}>
                  <span className={`badge badge-${selectedTx.riskLevel}`}>{selectedTx.riskLevel}</span>
                </div>
                <span className={`badge badge-${selectedTx.verdict}`}>{selectedTx.verdict}</span>
              </div>
            </div>

            <p style={{ fontSize: 13, color: '#cbd5e1', lineHeight: 1.5 }}>
              {parsedExplanation?.summary || selectedTx.triggeredRulesSummary}
            </p>

            <h4 style={{ fontSize: 13, color: '#94a3b8', textTransform: 'uppercase', letterSpacing: '0.04em', marginTop: 18 }}>
              Score Attribution Breakdown (Rules, ML &amp; Shadow)
            </h4>

            {(parsedExplanation?.contributions || []).map((c, idx) => (
              <div className="factor-card" key={`${c.factor}-${idx}`}>
                <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
                  <strong style={{ fontSize: 13 }}>{c.factor}</strong>
                  <span className="mono" style={{ color: c.points > 0 ? '#fb7185' : '#fbbf24', fontWeight: 600 }}>
                    {c.points > 0 ? `+${c.points} pts` : '0 pts (Shadow)'}
                  </span>
                </div>
                <div style={{ fontSize: 12, color: '#cbd5e1', marginBottom: 6 }}>{c.explanation}</div>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11, color: '#94a3b8' }}>
                  <span>Observed: <code style={{ color: '#e2e8f0' }}>{c.observedValue}</code></span>
                  <span>Baseline: <code>{c.baselineValue}</code></span>
                </div>
              </div>
            ))}

            {(!parsedExplanation?.contributions || parsedExplanation.contributions.length === 0) && (
              <div className="factor-card" style={{ color: '#6ee7b7', fontSize: 13 }}>
                No anomaly factors triggered. Transaction aligns with account baseline behavior.
              </div>
            )}

            <h4 style={{ fontSize: 13, color: '#94a3b8', textTransform: 'uppercase', letterSpacing: '0.04em', marginTop: 18 }}>
              Telemetry &amp; Ledger Snapshot
            </h4>
            <div className="factor-card mono" style={{ fontSize: 12, lineHeight: 1.7 }}>
              <div>Source: {selectedTx.sourceAccount} → Dest: {selectedTx.destinationAccount}</div>
              <div>Device: {selectedTx.deviceId || 'N/A'} | IP: {selectedTx.ipAddress || 'N/A'}</div>
              <div>Country/City: {selectedTx.country || 'N/A'} / {selectedTx.city || 'N/A'}</div>
              <div>MCC / Merchant: {selectedTx.merchantCategory || 'N/A'} / {selectedTx.merchantName || 'N/A'}</div>
              {selectedTx.oldBalanceOrig != null && (
                <div>
                  Origin Balance: {selectedTx.oldBalanceOrig} → {selectedTx.newBalanceOrig}
                </div>
              )}
              <div style={{ color: '#fbbf24', marginTop: 6 }}>
                Monitoring Mode: Experimental Fraud Monitoring (actualBankingAuthorization = false)
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
