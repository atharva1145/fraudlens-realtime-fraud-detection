import { useState } from 'react';
import { EyeOff, Laptop, Plus, Shield, SlidersHorizontal, UserCheck } from 'lucide-react';
import { api } from '../api';
import type { Account, AccountProfileResponse, FraudRule } from '../types';

interface Props {
  accounts: Account[];
  rules: FraudRule[];
  onRefresh: () => void;
}

export function AccountsRulesTab({ accounts, rules, onRefresh }: Props) {
  const [selectedProfile, setSelectedProfile] = useState<AccountProfileResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  const [newAccName, setNewAccName] = useState('');
  const [newAccEmail, setNewAccEmail] = useState('');
  const [newAccCountry, setNewAccCountry] = useState('US');
  const [newAccAvg, setNewAccAvg] = useState('250');

  const [devId, setDevId] = useState('');
  const [devLabel, setDevLabel] = useState('');

  const [ruleCode, setRuleCode] = useState('');
  const [ruleName, setRuleName] = useState('');
  const [ruleOp, setRuleOp] = useState('AMOUNT_GT');
  const [ruleCat, setRuleCat] = useState('AMOUNT_ANOMALY');
  const [ruleThreshold, setRuleThreshold] = useState('7500');
  const [ruleWeight, setRuleWeight] = useState('22');
  const [ruleShadow, setRuleShadow] = useState(false);

  const inspectAccount = async (accountNumber: string) => {
    try {
      const profile = await api.getAccountProfile(accountNumber);
      setSelectedProfile(profile);
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load account profile');
    }
  };

  const handleCreateAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      await api.createAccount({
        fullName: newAccName || 'Demo Customer',
        email: newAccEmail || `customer.${Date.now()}@fraudlens.local`,
        typicalCountry: newAccCountry,
        avgTransactionAmount: Number(newAccAvg) || 250,
        balance: 20000,
      });
      setNewAccName('');
      setNewAccEmail('');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create account');
    }
  };

  const handleStatusChange = async (accountNumber: string, status: string) => {
    try {
      await api.updateAccountStatus(accountNumber, status, `Analyst set status to ${status}`);
      await inspectAccount(accountNumber);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update status');
    }
  };

  const handleRegisterDevice = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedProfile || !devId.trim()) return;
    try {
      await api.registerDevice(selectedProfile.account.accountNumber, {
        deviceId: devId.trim(),
        deviceLabel: devLabel || 'Trusted Workstation',
        os: 'Web/Mobile',
        country: selectedProfile.account.typicalCountry,
        trusted: true,
        actor: 'ANALYST_UI',
      });
      setDevId('');
      setDevLabel('');
      await inspectAccount(selectedProfile.account.accountNumber);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to register device');
    }
  };

  const handleToggleRule = async (id: number) => {
    try {
      await api.toggleRule(id);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to toggle rule');
    }
  };

  const handleToggleShadow = async (id: number) => {
    try {
      await api.toggleShadowRule(id);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to toggle shadow mode');
    }
  };

  const handleCreateRule = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ruleCode.trim() || !ruleName.trim()) return;
    try {
      await api.createRule({
        ruleCode: ruleCode.trim().toUpperCase(),
        name: ruleName.trim(),
        description: `Custom rule (${ruleOp} @ ${ruleThreshold})`,
        category: ruleCat,
        operator: ruleOp,
        thresholdValue: Number(ruleThreshold),
        windowMinutes: 10,
        weightPoints: Number(ruleWeight),
        enabled: true,
        shadowMode: ruleShadow,
        severity: 'HIGH',
      });
      setRuleCode('');
      setRuleName('');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create rule');
    }
  };

  return (
    <div>
      {error && <div className="error-box">{error}</div>}

      <div className="grid-asymmetric">
        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">
              <UserCheck size={16} color="#38bdf8" />
              User &amp; Account Directory ({accounts.length})
            </h3>
          </div>
          <div className="table-wrap" style={{ maxHeight: 370, overflowY: 'auto' }}>
            <table>
              <thead>
                <tr>
                  <th>Account</th>
                  <th>Owner / Country</th>
                  <th>Baseline Avg</th>
                  <th>Tx / Flagged</th>
                  <th>Status</th>
                  <th>Tier</th>
                </tr>
              </thead>
              <tbody>
                {accounts.map((acc) => (
                  <tr
                    key={acc.accountNumber}
                    className={`clickable ${selectedProfile?.account.accountNumber === acc.accountNumber ? 'selected-row' : ''}`}
                    onClick={() => inspectAccount(acc.accountNumber)}
                  >
                    <td className="mono" style={{ fontSize: 12 }}>
                      {acc.accountNumber}
                      <div style={{ fontSize: 11, color: '#64748b' }}>{acc.accountType} · {acc.currency}</div>
                    </td>
                    <td style={{ fontSize: 12 }}>
                      <div>{acc.owner?.fullName || (acc.syntheticProfile ? 'Synthetic Profile' : 'Customer')}</div>
                      <div style={{ fontSize: 11, color: '#94a3b8' }}>Home: {acc.typicalCountry}</div>
                    </td>
                    <td className="mono" style={{ fontSize: 12 }}>${Number(acc.avgTransactionAmount).toFixed(2)}</td>
                    <td className="mono" style={{ fontSize: 12 }}>
                      {acc.totalTransactions} / <span style={{ color: acc.flaggedTransactions > 0 ? '#fb7185' : '#64748b' }}>{acc.flaggedTransactions}</span>
                    </td>
                    <td><span className={`badge badge-${acc.status}`}>{acc.status}</span></td>
                    <td><span className={`badge badge-${acc.riskTier === 'HIGH_RISK' ? 'CRITICAL' : acc.riskTier === 'ELEVATED' ? 'MEDIUM' : 'LOW'}`}>{acc.riskTier}</span></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <form onSubmit={handleCreateAccount} style={{ marginTop: 16, borderTop: '1px solid var(--border)', paddingTop: 14 }}>
            <div style={{ fontSize: 12, fontWeight: 600, marginBottom: 8, color: '#94a3b8' }}>
              Create New Customer &amp; Monitored Account (Requires Analyst/Admin)
            </div>
            <div className="form-grid">
              <input className="input" placeholder="Full Name" value={newAccName} onChange={(e) => setNewAccName(e.target.value)} required />
              <input className="input" type="email" placeholder="Email" value={newAccEmail} onChange={(e) => setNewAccEmail(e.target.value)} required />
              <input className="input" placeholder="Country (US/GB/IN)" value={newAccCountry} maxLength={3} onChange={(e) => setNewAccCountry(e.target.value.toUpperCase())} />
              <input className="input" type="number" placeholder="Baseline Avg ($)" value={newAccAvg} onChange={(e) => setNewAccAvg(e.target.value)} />
              <button className="btn btn-primary" type="submit">
                <Plus size={14} /> Add Account
              </button>
            </div>
          </form>
        </div>

        <div className="panel">
          <div className="panel-header">
            <h3 className="panel-title">
              <Laptop size={16} color="#10b981" />
              Account 360° &amp; Trusted Devices
            </h3>
          </div>
          {selectedProfile ? (
            <div>
              <div className="factor-card">
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
                  <strong className="mono">{selectedProfile.account.accountNumber}</strong>
                  <span className={`badge badge-${selectedProfile.account.status}`}>{selectedProfile.account.status}</span>
                </div>
                <div style={{ fontSize: 12, color: '#cbd5e1', lineHeight: 1.7 }}>
                  <div>Owner: {selectedProfile.account.owner?.fullName || 'Auto-provisioned'}</div>
                  <div>Balance: {selectedProfile.account.currency} {Number(selectedProfile.account.balance).toLocaleString()}</div>
                  <div>Open Cases: {selectedProfile.openCasesCount} · Recent Tx: {selectedProfile.recentTransactionsCount}</div>
                </div>
                <div style={{ display: 'flex', gap: 8, marginTop: 10, flexWrap: 'wrap' }}>
                  <button className="btn btn-success" onClick={() => handleStatusChange(selectedProfile.account.accountNumber, 'ACTIVE')}>
                    Set ACTIVE
                  </button>
                  <button className="btn" onClick={() => handleStatusChange(selectedProfile.account.accountNumber, 'UNDER_REVIEW')}>
                    Mark UNDER_REVIEW
                  </button>
                  <button className="btn btn-danger" onClick={() => handleStatusChange(selectedProfile.account.accountNumber, 'FROZEN')}>
                    Freeze Account
                  </button>
                </div>
              </div>

              <h4 style={{ fontSize: 12, color: '#94a3b8', textTransform: 'uppercase' }}>
                Known Devices ({selectedProfile.knownDevices.length})
              </h4>
              {selectedProfile.knownDevices.map((d) => (
                <div className="factor-card" key={d.id} style={{ padding: 10 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                    <span className="mono" style={{ fontSize: 12 }}>{d.deviceId}</span>
                    <span className={`badge ${d.trusted ? 'badge-LOW' : 'badge-HIGH'}`}>
                      {d.trusted ? 'TRUSTED' : 'UNTRUSTED'}
                    </span>
                  </div>
                  <div style={{ fontSize: 11, color: '#94a3b8', marginTop: 4 }}>
                    {d.deviceLabel} · {d.os} · {d.country} ({d.ipAddress || 'N/A'})
                  </div>
                </div>
              ))}

              <form onSubmit={handleRegisterDevice} style={{ display: 'flex', gap: 8, marginTop: 10, flexWrap: 'wrap' }}>
                <input className="input" style={{ flex: 1 }} placeholder="Device ID (e.g. DEV-MAC-01)" value={devId} onChange={(e) => setDevId(e.target.value)} required />
                <input className="input" style={{ flex: 1 }} placeholder="Label" value={devLabel} onChange={(e) => setDevLabel(e.target.value)} />
                <button className="btn btn-primary" type="submit">Trust Device</button>
              </form>
            </div>
          ) : (
            <div style={{ color: '#64748b', fontSize: 13, padding: 24, textAlign: 'center' }}>
              Select any account on the left to inspect trusted devices, behavioral baseline, and freeze controls.
            </div>
          )}
        </div>
      </div>

      <div className="panel">
        <div className="panel-header">
          <h3 className="panel-title">
            <SlidersHorizontal size={16} color="#38bdf8" />
            Configurable Rule Engine &amp; Shadow Testing ({rules.filter((r) => r.enabled).length}/{rules.length} active · Admin-Protected)
          </h3>
        </div>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Code</th>
                <th>Rule Name</th>
                <th>Category</th>
                <th>Operator</th>
                <th>Threshold</th>
                <th>Weight</th>
                <th>Mode</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {rules.map((r) => (
                <tr key={r.id}>
                  <td className="mono" style={{ fontSize: 12 }}>{r.ruleCode}</td>
                  <td>
                    <div style={{ fontWeight: 600 }}>{r.name}</div>
                    <div style={{ fontSize: 11, color: '#94a3b8' }}>{r.description}</div>
                  </td>
                  <td><span className="pill">{r.category}</span></td>
                  <td className="mono" style={{ fontSize: 12 }}>{r.operator}</td>
                  <td className="mono">{r.thresholdValue} ({r.windowMinutes}m)</td>
                  <td className="mono" style={{ color: '#fbbf24', fontWeight: 700 }}>+{r.weightPoints}</td>
                  <td>
                    <button
                      className={`btn ${r.shadowMode ? 'btn-danger' : ''}`}
                      onClick={() => handleToggleShadow(r.id)}
                      title="Shadow mode logs hits without affecting live score"
                    >
                      <EyeOff size={12} /> {r.shadowMode ? 'SHADOW (0 pts)' : 'LIVE'}
                    </button>
                  </td>
                  <td>
                    <button
                      className={`btn ${r.enabled ? 'btn-success' : ''}`}
                      onClick={() => handleToggleRule(r.id)}
                    >
                      <Shield size={13} /> {r.enabled ? 'Enabled' : 'Disabled'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <form onSubmit={handleCreateRule} style={{ marginTop: 16, borderTop: '1px solid var(--border)', paddingTop: 14 }}>
          <div style={{ fontSize: 12, fontWeight: 600, marginBottom: 8, color: '#94a3b8' }}>
            Add Custom Detection / Graph Rule (Requires ADMIN Sign-In)
          </div>
          <div className="form-grid">
            <input className="input" placeholder="Rule Code (e.g. CUSTOM_AMT_7K)" value={ruleCode} onChange={(e) => setRuleCode(e.target.value)} required />
            <input className="input" placeholder="Rule Display Name" value={ruleName} onChange={(e) => setRuleName(e.target.value)} required />
            <select className="select" value={ruleCat} onChange={(e) => setRuleCat(e.target.value)}>
              <option value="AMOUNT_ANOMALY">AMOUNT_ANOMALY</option>
              <option value="VELOCITY">VELOCITY</option>
              <option value="DEVICE_CHANGE">DEVICE_CHANGE</option>
              <option value="GEO_ANOMALY">GEO_ANOMALY</option>
              <option value="BALANCE_DRAIN">BALANCE_DRAIN</option>
              <option value="MERCHANT_RISK">MERCHANT_RISK</option>
              <option value="GRAPH_RING">GRAPH_RING</option>
            </select>
            <select className="select" value={ruleOp} onChange={(e) => setRuleOp(e.target.value)}>
              <option value="AMOUNT_GT">AMOUNT_GT</option>
              <option value="AMOUNT_MULTIPLIER_GT">AMOUNT_MULTIPLIER_GT</option>
              <option value="VELOCITY_COUNT_GT">VELOCITY_COUNT_GT</option>
              <option value="VELOCITY_AMOUNT_GT">VELOCITY_AMOUNT_GT</option>
              <option value="NEW_DEVICE">NEW_DEVICE</option>
              <option value="GEO_MISMATCH">GEO_MISMATCH</option>
              <option value="IMPOSSIBLE_TRAVEL">IMPOSSIBLE_TRAVEL</option>
              <option value="BALANCE_DRAIN_RATIO">BALANCE_DRAIN_RATIO</option>
              <option value="HIGH_RISK_MCC">HIGH_RISK_MCC</option>
              <option value="SHARED_DEVICE_RING">SHARED_DEVICE_RING</option>
              <option value="MULE_FAN_IN">MULE_FAN_IN</option>
            </select>
            <input className="input" type="number" step="0.1" placeholder="Threshold" value={ruleThreshold} onChange={(e) => setRuleThreshold(e.target.value)} />
            <input className="input" type="number" placeholder="Weight (1-100)" value={ruleWeight} onChange={(e) => setRuleWeight(e.target.value)} />
            <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 12, color: '#cbd5e1' }}>
              <input type="checkbox" checked={ruleShadow} onChange={(e) => setRuleShadow(e.target.checked)} />
              Shadow Mode
            </label>
            <button className="btn btn-primary" type="submit">
              <Plus size={14} /> Add Rule
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
