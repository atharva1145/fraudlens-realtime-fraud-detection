import { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ExternalLink,
  FlaskConical,
  KeyRound,
  LogOut,
  Shield,
  Sliders,
  Users,
} from 'lucide-react';
import { api, setStoredToken } from './api';
import { AccountsRulesTab } from './components/AccountsRulesTab';
import { InvestigationsTab } from './components/InvestigationsTab';
import { OverviewTab } from './components/OverviewTab';
import { SimulatorDatasetTab } from './components/SimulatorDatasetTab';
import type {
  Account,
  AlertNotificationLog,
  AuditLog,
  AuthSession,
  DashboardSummary,
  FraudAlert,
  FraudCase,
  FraudRule,
  TimeseriesPoint,
  TransactionRecord,
} from './types';

type TabKey = 'overview' | 'investigations' | 'accounts-rules' | 'simulator';

export function App() {
  const [tab, setTab] = useState<TabKey>('overview');
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [timeseries, setTimeseries] = useState<TimeseriesPoint[]>([]);
  const [transactions, setTransactions] = useState<TransactionRecord[]>([]);
  const [alerts, setAlerts] = useState<FraudAlert[]>([]);
  const [notifications, setNotifications] = useState<AlertNotificationLog[]>([]);
  const [cases, setCases] = useState<FraudCase[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLog[]>([]);
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [rules, setRules] = useState<FraudRule[]>([]);
  const [sseConnected, setSseConnected] = useState(false);
  const [auth, setAuth] = useState<{ email: string; role: AuthSession['role']; displayName: string }>({
    email: '',
    role: 'ANONYMOUS',
    displayName: 'Guest (Read-Only)',
  });
  const [error, setError] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    try {
      const [s, ts, txs, als, notifs, cs, logs, accs, rls, me] = await Promise.all([
        api.getDashboardSummary(),
        api.getTimeseries(),
        api.listTransactions(),
        api.listAlerts(),
        api.listNotificationLogs(),
        api.listCases(),
        api.getAuditLogs(),
        api.listAccounts(),
        api.listRules(),
        api.me(),
      ]);
      setSummary(s);
      setTimeseries(ts);
      setTransactions(txs);
      setAlerts(als);
      setNotifications(notifs);
      setCases(cs);
      setAuditLogs(logs);
      setAccounts(accs);
      setRules(rls);
      setAuth({
        email: me.email || '',
        role: me.role,
        displayName: me.displayName || 'Guest (Read-Only)',
      });
      setError(null);
    } catch (err) {
      setError(
        err instanceof Error
          ? `Backend unreachable (${err.message}). Ensure Spring Boot is running on port 8080.`
          : 'Failed to connect to FraudLens backend.',
      );
    }
  }, []);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  useEffect(() => {
    const es = api.subscribeStream(() => {
      void loadAll();
    });
    es.onopen = () => setSseConnected(true);
    es.onerror = () => setSseConnected(false);
    return () => {
      es.close();
      setSseConnected(false);
    };
  }, [loadAll]);

  const quickLogin = async (email: string, password: string) => {
    try {
      const session = await api.login(email, password);
      setAuth({ email: session.email, role: session.role, displayName: session.displayName });
      setError(null);
      void loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Login failed');
    }
  };

  const logout = () => {
    setStoredToken(null);
    setAuth({ email: '', role: 'ANONYMOUS', displayName: 'Guest (Read-Only)' });
  };

  return (
    <div className="app-shell">
      <div className="disclaimer-banner">
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <AlertTriangle size={15} color="#fbbf24" />
          <span>
            <strong>EXPERIMENTAL MONITORING MODE:</strong>{' '}
            {summary?.disclaimer ||
              'FraudLens evaluates transaction risk and triggers investigation alerts. It does NOT perform actual banking authorization or fund settlement.'}
          </span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <span className="mono" style={{ fontSize: 11 }}>
            ML: {summary?.mlModelName || 'Calibrated-LogReg'} · bankingAuth: false
          </span>
          <a
            href="/swagger-ui.html"
            target="_blank"
            rel="noreferrer"
            style={{ color: '#7dd3fc', fontSize: 11, display: 'inline-flex', alignItems: 'center', gap: 4, textDecoration: 'none' }}
          >
            OpenAPI Docs <ExternalLink size={11} />
          </a>
        </div>
      </div>

      <header className="topbar">
        <div className="brand">
          <div className="brand-icon">
            <Shield size={20} />
          </div>
          <div>
            <h1>FraudLens</h1>
            <span>Real-Time Financial Transaction Monitoring &amp; Explainable Risk Platform</span>
          </div>
        </div>

        <nav className="nav-tabs">
          <button
            className={`nav-tab ${tab === 'overview' ? 'active' : ''}`}
            onClick={() => setTab('overview')}
          >
            <Activity size={15} /> Live Monitor
          </button>
          <button
            className={`nav-tab ${tab === 'investigations' ? 'active' : ''}`}
            onClick={() => setTab('investigations')}
          >
            <AlertTriangle size={15} /> Alerts &amp; Cases ({cases.filter((c) => c.status === 'OPEN' || c.status === 'IN_REVIEW').length})
          </button>
          <button
            className={`nav-tab ${tab === 'accounts-rules' ? 'active' : ''}`}
            onClick={() => setTab('accounts-rules')}
          >
            <Users size={15} /> Accounts &amp; Rules
          </button>
          <button
            className={`nav-tab ${tab === 'simulator' ? 'active' : ''}`}
            onClick={() => setTab('simulator')}
          >
            <FlaskConical size={15} /> Datasets &amp; Simulator
          </button>
        </nav>

        <div className="status-pills" style={{ flexWrap: 'wrap' }}>
          <span className={`pill ${sseConnected ? 'live' : ''}`}>
            <span className="dot" />
            {sseConnected ? 'SSE Live' : 'SSE Standby'}
          </span>
          <span className="pill">
            <Sliders size={12} />
            {summary?.eventTransport || 'Spring Boot 4'}
          </span>

          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <span className={`badge ${auth.role === 'ADMIN' ? 'badge-CRITICAL' : auth.role === 'ANALYST' ? 'badge-LOW' : 'badge-MEDIUM'}`}>
              <KeyRound size={11} /> {auth.role}
            </span>
            {auth.role === 'ANONYMOUS' ? (
              <>
                <button className="btn" onClick={() => void quickLogin('sophia.vance@fraudlens.io', 'Analyst@123')}>
                  Sign in Analyst
                </button>
                <button className="btn btn-primary" onClick={() => void quickLogin('admin@fraudlens.io', 'Admin@123')}>
                  Sign in Admin
                </button>
              </>
            ) : (
              <>
                <span style={{ fontSize: 11, color: '#94a3b8' }}>{auth.displayName}</span>
                <button className="btn" onClick={logout} title="Sign out">
                  <LogOut size={12} />
                </button>
              </>
            )}
          </div>
        </div>
      </header>

      <main className="main-content">
        {error && <div className="error-box">{error}</div>}

        {tab === 'overview' && (
          <OverviewTab
            summary={summary}
            timeseries={timeseries}
            transactions={transactions}
            onRefresh={() => void loadAll()}
          />
        )}

        {tab === 'investigations' && (
          <InvestigationsTab
            alerts={alerts}
            notifications={notifications}
            cases={cases}
            auditLogs={auditLogs}
            onRefresh={() => void loadAll()}
          />
        )}

        {tab === 'accounts-rules' && (
          <AccountsRulesTab
            accounts={accounts}
            rules={rules}
            onRefresh={() => void loadAll()}
          />
        )}

        {tab === 'simulator' && (
          <SimulatorDatasetTab onDataMutated={() => void loadAll()} />
        )}
      </main>
    </div>
  );
}

export default App;
