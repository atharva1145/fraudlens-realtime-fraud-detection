import type {
  Account,
  AccountProfileResponse,
  AlertNotificationLog,
  AuditLog,
  AuthSession,
  DashboardSummary,
  DatasetEvaluationResult,
  FraudAlert,
  FraudCase,
  FraudRule,
  TimeseriesPoint,
  TransactionEvaluationResponse,
  TransactionRecord,
} from './types';

const API_BASE = '/api/v1';
const TOKEN_KEY = 'fraudlens_jwt_token';

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setStoredToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token);
  else localStorage.removeItem(TOKEN_KEY);
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const token = getStoredToken();
  const res = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers: {
      ...(init?.body instanceof FormData ? {} : { 'Content-Type': 'application/json' }),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(init?.headers || {}),
    },
  });
  if (!res.ok) {
    const text = await res.text();
    let msg = `HTTP ${res.status}`;
    if (res.status === 401 || res.status === 403) {
      msg = `Access denied (${res.status}). Sign in with ANALYST or ADMIN role to perform this action.`;
    }
    try {
      const parsed = JSON.parse(text);
      if (parsed.message) msg = parsed.message;
    } catch {
      if (text && res.status !== 401 && res.status !== 403) msg = text;
    }
    throw new Error(msg);
  }
  return res.json() as Promise<T>;
}

export const api = {
  login: async (email: string, password: string): Promise<AuthSession> => {
    const res = await request<AuthSession>('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
    setStoredToken(res.accessToken);
    return res;
  },

  me: () =>
    request<{ authenticated: boolean; email?: string; role: AuthSession['role']; displayName?: string }>('/auth/me'),

  getDashboardSummary: () => request<DashboardSummary>('/dashboard/summary'),

  getTimeseries: () => request<TimeseriesPoint[]>('/dashboard/timeseries'),

  listTransactions: (flaggedOnly?: boolean, accountNumber?: string) => {
    const params = new URLSearchParams();
    if (flaggedOnly) params.set('flaggedOnly', 'true');
    if (accountNumber) params.set('accountNumber', accountNumber);
    const qs = params.toString();
    return request<TransactionRecord[]>(`/transactions${qs ? `?${qs}` : ''}`);
  },

  ingestTransaction: (payload: Record<string, unknown>) =>
    request<TransactionEvaluationResponse>('/transactions', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  sandboxAuthorize: (payload: Record<string, unknown>) =>
    request<{
      sandboxAuthorizationCode: string;
      actualBankingAuthorization: boolean;
      environment: string;
      disclaimer: string;
      fraudEvaluation: TransactionEvaluationResponse;
    }>('/sandbox-gateway/authorize', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  listAlerts: (status?: string) =>
    request<FraudAlert[]>(`/alerts${status ? `?status=${encodeURIComponent(status)}` : ''}`),

  listNotificationLogs: () => request<AlertNotificationLog[]>('/alerts/notifications'),

  updateAlertStatus: (alertId: string, status: string, actor: string, notes: string) =>
    request<FraudAlert>(`/alerts/${encodeURIComponent(alertId)}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status, actor, notes }),
    }),

  listCases: (status?: string) =>
    request<FraudCase[]>(`/cases${status ? `?status=${encodeURIComponent(status)}` : ''}`),

  updateCase: (
    caseId: string,
    payload: {
      status?: string;
      assignedTo?: string;
      resolutionNotes?: string;
      actor?: string;
      freezeAccount?: boolean;
    },
  ) =>
    request<FraudCase>(`/cases/${encodeURIComponent(caseId)}`, {
      method: 'PATCH',
      body: JSON.stringify(payload),
    }),

  getAuditLogs: (entityType?: string, entityId?: string) => {
    const params = new URLSearchParams();
    if (entityType) params.set('entityType', entityType);
    if (entityId) params.set('entityId', entityId);
    const qs = params.toString();
    return request<AuditLog[]>(`/audit-logs${qs ? `?${qs}` : ''}`);
  },

  listAccounts: () => request<Account[]>('/accounts'),

  getAccountProfile: (accountNumber: string) =>
    request<AccountProfileResponse>(`/accounts/${encodeURIComponent(accountNumber)}`),

  createAccount: (payload: Record<string, unknown>) =>
    request<Account>('/accounts', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  updateAccountStatus: (accountNumber: string, status: string, reason: string) =>
    request<Account>(`/accounts/${encodeURIComponent(accountNumber)}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status, actor: 'ANALYST_UI', reason }),
    }),

  registerDevice: (accountNumber: string, payload: Record<string, unknown>) =>
    request('/accounts/' + encodeURIComponent(accountNumber) + '/devices', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  listRules: () => request<FraudRule[]>('/rules'),

  toggleRule: (id: number) =>
    request<FraudRule>(`/rules/${id}/toggle`, { method: 'PATCH' }),

  toggleShadowRule: (id: number) =>
    request<FraudRule>(`/rules/${id}/shadow`, { method: 'PATCH' }),

  updateRule: (id: number, payload: Record<string, unknown>) =>
    request<FraudRule>(`/rules/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload),
    }),

  createRule: (payload: Record<string, unknown>) =>
    request<FraudRule>('/rules', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  generateSynthetic: (scenario: string, count: number) =>
    request<TransactionEvaluationResponse[]>(
      `/simulator/generate?scenario=${encodeURIComponent(scenario)}&count=${count}`,
      { method: 'POST' },
    ),

  evaluateBuiltinDataset: (datasetType: string, maxRows = 100) =>
    request<DatasetEvaluationResult>(
      `/datasets/evaluate/builtin?datasetType=${encodeURIComponent(datasetType)}&maxRows=${maxRows}`,
      { method: 'POST' },
    ),

  evaluateUploadedDataset: (datasetType: string, file: File, maxRows = 500) => {
    const fd = new FormData();
    fd.append('file', file);
    return request<DatasetEvaluationResult>(
      `/datasets/evaluate/upload?datasetType=${encodeURIComponent(datasetType)}&maxRows=${maxRows}`,
      { method: 'POST', body: fd },
    );
  },

  subscribeStream: (onEvent: (type: string, data: unknown) => void): EventSource => {
    const es = new EventSource(`${API_BASE}/alerts/stream`);
    es.addEventListener('transaction-scored', (e) => {
      try {
        onEvent('transaction-scored', JSON.parse((e as MessageEvent).data));
      } catch {
        // ignore
      }
    });
    es.addEventListener('fraud-alert', (e) => {
      try {
        onEvent('fraud-alert', JSON.parse((e as MessageEvent).data));
      } catch {
        // ignore
      }
    });
    return es;
  },
};
