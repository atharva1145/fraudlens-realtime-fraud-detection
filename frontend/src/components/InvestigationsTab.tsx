import { useState } from 'react';
import { BellRing, CheckCircle2, FileCheck2, History, RadioTower, ShieldOff } from 'lucide-react';
import { api } from '../api';
import type { AlertNotificationLog, AuditLog, FraudAlert, FraudCase } from '../types';

interface Props {
  alerts: FraudAlert[];
  notifications: AlertNotificationLog[];
  cases: FraudCase[];
  auditLogs: AuditLog[];
  onRefresh: () => void;
}

export function InvestigationsTab({ alerts, notifications, cases, auditLogs, onRefresh }: Props) {
  const [selectedCase, setSelectedCase] = useState<FraudCase | null>(null);
  const [status, setStatus] = useState('IN_REVIEW');
  const [assignedTo, setAssignedTo] = useState('sophia.vance@fraudlens.io');
  const [notes, setNotes] = useState('');
  const [freezeAccount, setFreezeAccount] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const openCaseEditor = (c: FraudCase) => {
    setSelectedCase(c);
    setStatus(c.status);
    setAssignedTo(c.assignedTo || 'sophia.vance@fraudlens.io');
    setNotes(c.resolutionNotes || '');
    setFreezeAccount(false);
    setError(null);
  };

  const handleSaveCase = async () => {
    if (!selectedCase) return;
    setBusy(true);
    setError(null);
    try {
      await api.updateCase(selectedCase.caseId, {
        status,
        assignedTo,
        resolutionNotes: notes,
        actor: assignedTo || 'ANALYST',
        freezeAccount,
      });
      setSelectedCase(null);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update case');
    } finally {
      setBusy(false);
    }
  };

  const handleAckAlert = async (alertId: string, nextStatus: string) => {
    try {
      await api.updateAlertStatus(alertId, nextStatus, 'sophia.vance@fraudlens.io', `Alert marked ${nextStatus}`);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update alert');
    }
  };

  return (
    <div>
      {error && <div className="error-box">{error}</div>}

      <div className="grid-asymmetric">
        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">
              <FileCheck2 size={16} color="#f43f5e" />
              Fraud Investigation Cases ({cases.length})
            </h3>
            <button className="btn" onClick={onRefresh}>
              Refresh
            </button>
          </div>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Case ID</th>
                  <th>Account / Tx</th>
                  <th>Score</th>
                  <th>Status</th>
                  <th>Assigned To</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {cases.map((c) => (
                  <tr key={c.caseId}>
                    <td className="mono" style={{ fontSize: 12 }}>
                      {c.caseId}
                      <div style={{ fontSize: 11, color: '#94a3b8' }}>{c.priority}</div>
                    </td>
                    <td style={{ fontSize: 12 }}>
                      <div className="mono">{c.accountNumber}</div>
                      <div className="mono" style={{ color: '#64748b', fontSize: 11 }}>{c.transactionId}</div>
                    </td>
                    <td className="mono" style={{ fontWeight: 700 }}>{c.riskScore}</td>
                    <td>
                      <span className={`badge badge-${c.status}`}>{c.status}</span>
                    </td>
                    <td style={{ fontSize: 12, color: '#cbd5e1' }}>{c.assignedTo || 'Unassigned'}</td>
                    <td>
                      <button className="btn btn-primary" onClick={() => openCaseEditor(c)}>
                        Investigate
                      </button>
                    </td>
                  </tr>
                ))}
                {cases.length === 0 && (
                  <tr>
                    <td colSpan={6} style={{ textAlign: 'center', color: '#64748b', padding: 24 }}>
                      No investigation cases open yet.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>

        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">
              <BellRing size={16} color="#f59e0b" />
              Suspicious Activity Alerts ({alerts.length})
            </h3>
          </div>
          <div style={{ maxHeight: 420, overflowY: 'auto' }}>
            {alerts.map((a) => (
              <div className="factor-card" key={a.alertId}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
                  <span className="mono" style={{ fontSize: 12, color: '#94a3b8' }}>{a.alertId}</span>
                  <div style={{ display: 'flex', gap: 6 }}>
                    <span className={`badge badge-${a.severity}`}>{a.severity}</span>
                    <span className={`badge badge-${a.status}`}>{a.status}</span>
                  </div>
                </div>
                <div style={{ fontWeight: 600, fontSize: 13, marginBottom: 4 }}>{a.title}</div>
                <div style={{ fontSize: 12, color: '#94a3b8', marginBottom: 8 }}>{a.summary}</div>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span className="mono" style={{ fontSize: 11, color: '#64748b' }}>
                    {a.dispatchChannel}
                  </span>
                  {a.status === 'NEW' && (
                    <button
                      className="btn"
                      onClick={() => handleAckAlert(a.alertId, 'ACKNOWLEDGED')}
                    >
                      <CheckCircle2 size={13} /> Acknowledge
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>

      {selectedCase && (
        <div className="panel" style={{ marginBottom: 20, borderColor: '#38bdf8' }}>
          <div className="panel-header">
            <h3 className="panel-title">
              Resolve Case: <span className="mono">{selectedCase.caseId}</span> ({selectedCase.accountNumber})
            </h3>
            <button className="btn" onClick={() => setSelectedCase(null)}>
              Cancel
            </button>
          </div>
          <div className="form-grid" style={{ marginBottom: 12 }}>
            <div className="field">
              <label>Disposition / Workflow Status</label>
              <select className="select" value={status} onChange={(e) => setStatus(e.target.value)}>
                <option value="OPEN">OPEN</option>
                <option value="IN_REVIEW">IN_REVIEW</option>
                <option value="ESCALATED">ESCALATED</option>
                <option value="RESOLVED_CONFIRMED_FRAUD">RESOLVED_CONFIRMED_FRAUD</option>
                <option value="RESOLVED_FALSE_POSITIVE">RESOLVED_FALSE_POSITIVE</option>
              </select>
            </div>
            <div className="field">
              <label>Assigned Investigator</label>
              <input
                className="input"
                value={assignedTo}
                onChange={(e) => setAssignedTo(e.target.value)}
              />
            </div>
            <div className="field" style={{ justifyContent: 'flex-end' }}>
              <label style={{ display: 'flex', alignItems: 'center', gap: 8, cursor: 'pointer', paddingTop: 18 }}>
                <input
                  type="checkbox"
                  checked={freezeAccount}
                  onChange={(e) => setFreezeAccount(e.target.checked)}
                />
                <ShieldOff size={14} color="#f43f5e" />
                Freeze account on Confirmed Fraud
              </label>
            </div>
          </div>
          <div className="field" style={{ marginBottom: 12 }}>
            <label>Investigation Findings &amp; Audit Notes</label>
            <textarea
              className="textarea"
              rows={3}
              placeholder="Document evidence reviewed, customer contact outcome, and rationale..."
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
            />
          </div>
          <button className="btn btn-primary" disabled={busy} onClick={handleSaveCase}>
            {busy ? 'Saving...' : 'Commit Case Decision & Record Audit Log'}
          </button>
        </div>
      )}

      <div className="panel" style={{ marginBottom: 20 }}>
        <div className="panel-header">
          <h3 className="panel-title">
            <RadioTower size={16} color="#10b981" />
            Alert Delivery &amp; Kafka DLQ Telemetry ({notifications.length})
          </h3>
          <span className="kpi-sub">Downstream SSE / Webhook / Kafka DLQ dispatch outcomes</span>
        </div>
        <div className="table-wrap" style={{ maxHeight: 230, overflowY: 'auto' }}>
          <table>
            <thead>
              <tr>
                <th>Time</th>
                <th>Alert / Tx</th>
                <th>Channel</th>
                <th>Destination</th>
                <th>Status</th>
                <th>Attempts</th>
              </tr>
            </thead>
            <tbody>
              {notifications.slice(0, 25).map((n) => (
                <tr key={n.id}>
                  <td className="mono" style={{ fontSize: 11, color: '#94a3b8' }}>
                    {new Date(n.createdAt).toLocaleString()}
                  </td>
                  <td className="mono" style={{ fontSize: 12 }}>
                    {n.alertId} <span style={{ color: '#64748b' }}>({n.transactionId})</span>
                  </td>
                  <td className="mono" style={{ fontSize: 12 }}>{n.channel}</td>
                  <td style={{ fontSize: 12 }}>{n.destination || '—'}</td>
                  <td>
                    <span className={`badge ${n.deliveryStatus === 'DELIVERED' ? 'badge-LOW' : 'badge-CRITICAL'}`}>
                      {n.deliveryStatus}
                    </span>
                  </td>
                  <td className="mono">{n.attemptCount}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="panel">
        <div className="panel-header">
          <h3 className="panel-title">
            <History size={16} color="#38bdf8" />
            Immutable Audit History
          </h3>
          <span className="kpi-sub">Chronological compliance trail across cases, alerts, accounts &amp; rules</span>
        </div>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Timestamp</th>
                <th>Entity</th>
                <th>Action</th>
                <th>Actor</th>
                <th>Transition</th>
                <th>Details</th>
              </tr>
            </thead>
            <tbody>
              {auditLogs.slice(0, 40).map((log) => (
                <tr key={log.id}>
                  <td className="mono" style={{ fontSize: 11, color: '#94a3b8' }}>
                    {new Date(log.createdAt).toLocaleString()}
                  </td>
                  <td className="mono" style={{ fontSize: 12 }}>
                    {log.entityType}:{log.entityId}
                  </td>
                  <td style={{ fontWeight: 600, fontSize: 12 }}>{log.action}</td>
                  <td style={{ fontSize: 12 }}>{log.actor}</td>
                  <td className="mono" style={{ fontSize: 11 }}>
                    {log.previousState ? `${log.previousState} → ` : ''}
                    <span style={{ color: '#38bdf8' }}>{log.newState || '—'}</span>
                  </td>
                  <td style={{ fontSize: 12, color: '#cbd5e1' }}>{log.details}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
