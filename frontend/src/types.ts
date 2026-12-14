export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type MonitoringVerdict =
  | 'MONITOR_ALLOW'
  | 'STEP_UP_CHALLENGE'
  | 'HOLD_FOR_REVIEW'
  | 'BLOCK_RECOMMENDED';

export interface AuthSession {
  accessToken: string;
  email: string;
  role: 'ADMIN' | 'ANALYST' | 'VIEWER' | 'ANONYMOUS';
  displayName: string;
}

export interface ScoreContribution {
  factor: string;
  category: string;
  points: number;
  maxPoints: number;
  observedValue: string;
  baselineValue: string;
  explanation: string;
}

export interface RuleHit {
  ruleCode: string;
  ruleName: string;
  category: string;
  severity: string;
  pointsAdded: number;
  evidence: string;
  explanation: string;
}

export interface TransactionRecord {
  id: number;
  transactionId: string;
  sourceAccount: string;
  destinationAccount: string;
  type: string;
  channel: string;
  amount: number;
  currency: string;
  oldBalanceOrig?: number;
  newBalanceOrig?: number;
  oldBalanceDest?: number;
  newBalanceDest?: number;
  deviceId?: string;
  ipAddress?: string;
  country?: string;
  city?: string;
  merchantCategory?: string;
  merchantName?: string;
  datasetSource: string;
  mlFraudProbability?: number;
  timestamp: string;
  riskScore: number;
  riskLevel: RiskLevel;
  verdict: MonitoringVerdict;
  flagged: boolean;
  rulesTriggeredCount: number;
  triggeredRulesSummary: string;
  shadowRulesSummary?: string;
  explanationJson?: string;
  groundTruthFraud?: boolean | null;
  processingTimeMs: number;
}

export interface TransactionEvaluationResponse {
  transactionId: string;
  sourceAccount: string;
  destinationAccount: string;
  type: string;
  channel: string;
  amount: number;
  currency: string;
  timestamp: string;
  riskScore: number;
  riskLevel: RiskLevel;
  verdict: MonitoringVerdict;
  flagged: boolean;
  mlFraudProbability: number;
  alertId?: string;
  caseId?: string;
  triggeredRules: RuleHit[];
  shadowRules: RuleHit[];
  scoreContributions: ScoreContribution[];
  summaryExplanation: string;
  processingTimeMs: number;
  monitoringMode: string;
  actualBankingAuthorization: boolean;
  disclaimer: string;
}

export interface DashboardSummary {
  monitoringMode: string;
  actualBankingAuthorization: boolean;
  disclaimer: string;
  eventTransport: string;
  mlModelName?: string;
  totalTransactions: number;
  flaggedTransactions: number;
  flaggedRatePercent: number;
  averageRiskScore: number;
  averageProcessingMs: number;
  openAlerts: number;
  openCases: number;
  totalAccounts: number;
  frozenAccounts: number;
  activeRules: number;
  riskDistribution: Record<RiskLevel, number>;
  channelBreakdown: Record<string, number>;
}

export interface TimeseriesPoint {
  bucketUtc: string;
  totalCount: number;
  flaggedCount: number;
  avgRiskScore: number;
}

export interface FraudAlert {
  id: number;
  alertId: string;
  transactionId: string;
  accountNumber: string;
  riskScore: number;
  severity: string;
  status: string;
  title: string;
  summary: string;
  triggeredRules: string;
  dispatchChannel: string;
  createdAt: string;
  acknowledgedAt?: string;
  acknowledgedBy?: string;
}

export interface AlertNotificationLog {
  id: number;
  alertId: string;
  transactionId: string;
  channel: string;
  deliveryStatus: string;
  attemptCount: number;
  destination?: string;
  errorMessage?: string;
  createdAt: string;
}

export interface FraudCase {
  id: number;
  caseId: string;
  alertId?: string;
  transactionId: string;
  accountNumber: string;
  title: string;
  priority: string;
  status: string;
  assignedTo?: string;
  riskScore: number;
  resolutionNotes?: string;
  createdAt: string;
  updatedAt: string;
  resolvedAt?: string;
}

export interface AuditLog {
  id: number;
  entityType: string;
  entityId: string;
  action: string;
  actor: string;
  previousState?: string;
  newState?: string;
  details?: string;
  createdAt: string;
}

export interface Account {
  id: number;
  accountNumber: string;
  owner?: {
    userId: string;
    fullName: string;
    email: string;
    homeCountry: string;
    kycVerified: boolean;
  };
  accountType: string;
  currency: string;
  balance: number;
  avgTransactionAmount: number;
  stdDevAmount: number;
  typicalCountry: string;
  status: string;
  riskTier: string;
  totalTransactions: number;
  flaggedTransactions: number;
  syntheticProfile: boolean;
  updatedAt: string;
}

export interface KnownDevice {
  id: number;
  accountNumber: string;
  deviceId: string;
  deviceLabel?: string;
  os?: string;
  ipAddress?: string;
  country?: string;
  trusted: boolean;
  firstSeenAt: string;
  lastSeenAt: string;
}

export interface AccountProfileResponse {
  account: Account;
  knownDevices: KnownDevice[];
  recentTransactionsCount: number;
  openCasesCount: number;
}

export interface FraudRule {
  id: number;
  ruleCode: string;
  name: string;
  description: string;
  category: string;
  operator: string;
  thresholdValue: number;
  windowMinutes: number;
  weightPoints: number;
  enabled: boolean;
  shadowMode: boolean;
  severity: string;
}

export interface ThresholdPoint {
  threshold: number;
  flaggedCount: number;
  precision: number;
  recall: number;
  f1Score: number;
  falsePositiveRate: number;
}

export interface DatasetEvaluationResult {
  datasetType: string;
  evaluatedRows: number;
  actualFraudCount: number;
  predictedFraudCount: number;
  truePositives: number;
  falsePositives: number;
  trueNegatives: number;
  falseNegatives: number;
  precision: number;
  recall: number;
  f1Score: number;
  accuracy: number;
  falsePositiveRate: number;
  avgProcessingTimeMs: number;
  thresholdSweep: ThresholdPoint[];
  sampleRows: Array<{
    transactionId: string;
    account: string;
    amount: number;
    riskScore: number;
    riskLevel: string;
    predictedFraud: boolean;
    actualFraud: boolean;
    topExplanation: string;
  }>;
}
