export type SyncTransaction = {
  id: string;
  sourceBankCode: string | null;
  type: "DEBIT" | "CREDIT" | "TRANSFER" | string;
  amountMinor: number;
  currencyCode: string;
  channel: string;
  instrumentType: string;
  instrumentLastDigits: string | null;
  merchantName: string | null;
  reference: string | null;
  availableBalanceMinor: number | null;
  occurredAtEpochMs: number;
  createdAtEpochMs: number;
  updatedAtEpochMs: number;
  deletedAtEpochMs: number | null;
  categoryId: string | null;
  accountId: string | null;
  transferCounterpartyAccountId: string | null;
  /** Absent on older APKs; absent means not a possible duplicate. */
  isPossibleDuplicate?: boolean;
  /** Notification / statement text when the phone syncs it; null on older APKs. */
  descriptionRaw?: string | null;
  /** Optional user note; null/absent on older APKs. */
  note?: string | null;
  /** Optional tags; empty/absent on older APKs. */
  tags?: string[];
  counterpartyId?: string | null;
};

export type CreateTransactionRequest = {
  amountMinor: number;
  merchantName?: string | null;
  type: string;
  channel?: string;
  instrumentLastDigits?: string | null;
  accountId?: string | null;
  categoryId?: string | null;
  note?: string | null;
  tags?: string[];
  occurredAtEpochMs?: number | null;
};

export type SyncAccount = {
  id: string;
  displayName: string;
  kind: string;
  bankCode: string | null;
  lastDigits: string | null;
  currencyCode: string;
  creditLimitMinor: number | null;
  rewardBaseBps: number | null;
  rewardCategoryJson: string | null;
  colorHex: string | null;
  isArchived: boolean;
  isApproved: boolean;
  updatedAtEpochMs: number;
  deletedAtEpochMs: number | null;
  /** User-set card cycle closing day (1–31). Older phones omit it. */
  statementDay?: number | null;
  /** Rupee value of one reward point in milli-rupees (₹0.25 = 250; 1..100000). Null/absent = not set. */
  pointValueMilliRupees?: number | null;
  /** Utilization target percent (0 = off, 1..100). Older phones omit it; treat absent as 30. Read-only here. */
  utilizationTargetPercent?: number;
  /** Off stops own-transfer proposals to it. Older phones omit it; treat absent as true. */
  isOwnAccount?: boolean;
};

export type RewardKind = "EARNED" | "REDEEMED" | "EXPIRED" | "BALANCE";

/** BALANCE is a statement balance snapshot; the others are movements. */
export type SyncRewardEntry = {
  id: string;
  accountId: string;
  kind: RewardKind | string;
  points: number;
  occurredAtEpochMs: number;
  note: string | null;
  updatedAtEpochMs: number;
  deletedAtEpochMs: number | null;
};

export type SyncRewardEntriesResponse = {
  items: SyncRewardEntry[];
};

export type RewardEntryCreateRequest = {
  accountId: string;
  kind: RewardKind;
  points: number;
  occurredAtEpochMs: number;
  note?: string | null;
};

/** Rewards and charges printed on one card statement; each null when not printed. */
export type StatementRewardsBody = {
  cashbackMinor: number | null;
  pointsEarned: number | null;
  pointsLabel: string | null;
  interestMinor: number | null;
  feesMinor: number | null;
  gstMinor: number | null;
};

/** One saved statement summary (GET /api/v1/rewards/statements). One per card and period end. */
export type SyncStatementSummary = StatementRewardsBody & {
  id: string;
  accountId: string;
  sourceBankCode: string;
  periodStartEpochMs: number;
  periodEndEpochMs: number;
  /** The EARNED points entry this statement created, if any. */
  rewardEntryId: string | null;
  updatedAtEpochMs: number;
};

export type SyncStatementSummariesResponse = {
  items: SyncStatementSummary[];
};

export type SyncStatement = {
  id: string;
  accountId: string;
  totalDueMinor: number;
  minimumDueMinor: number | null;
  dueDateEpochMs: number;
  statementDateEpochMs: number | null;
  paidMinor: number;
  status: string;
  isOverdue?: boolean;
  updatedAtEpochMs: number;
  deletedAtEpochMs: number | null;
};

export type SyncCursor = {
  updatedAtEpochMs: number;
  id: string;
};

export type SyncCounterpartyIdentifier = {
  id: string;
  idType: string;
  normalizedValue: string;
  source: string;
  confidence: number;
  lastSeenAtEpochMs: number;
};

export type SyncCounterparty = {
  id: string;
  kind: string;
  displayName: string;
  defaultCategoryId: string | null;
  identifiers: SyncCounterpartyIdentifier[];
  updatedAtEpochMs: number;
  deletedAtEpochMs: number | null;
};

export type SyncCounterpartiesPage = {
  items: SyncCounterparty[];
  nextCursor: SyncCursor | null;
};

export type SyncPage = {
  items: SyncTransaction[];
  nextCursor: SyncCursor | null;
};

export type SyncAccountsPage = {
  items: SyncAccount[];
  nextCursor: SyncCursor | null;
};

export type SyncStatementsPage = {
  items: SyncStatement[];
  nextCursor: SyncCursor | null;
};

export type SyncConflict = {
  id: string;
  currentUpdatedAtEpochMs: number;
};

export type SyncMutation = {
  id: string;
  updatedAtEpochMs: number;
};

export type AccountUpdateRequest = {
  displayName: string;
  creditLimitMinor: number | null;
  rewardBaseBps: number | null;
  rewardCategoryJson: string | null;
  colorHex: string | null;
  isArchived: boolean;
  isApproved: boolean;
  updatedAtEpochMs: number;
  /** Omitted = unchanged on the phone; null = clear; 1–31 = set. */
  statementDay?: number | null;
};

export type AccountCreateRequest = {
  displayName: string;
  kind: string;
  bankCode: string;
  lastDigits: string;
  currencyCode?: string;
  creditLimitMinor: number | null;
  rewardBaseBps: number | null;
  rewardCategoryJson: string | null;
  colorHex: string | null;
  isArchived: boolean;
  isApproved: boolean;
  updatedAtEpochMs: number;
  statementDay?: number | null;
};

export type StatementPaymentRequest = {
  paidMinor: number;
  status: string;
  updatedAtEpochMs: number;
};

export type StatementImportTxn = {
  occurredAtEpochMs: number;
  type: "DEBIT" | "CREDIT";
  amountMinor: number;
  currencyCode: "INR";
  channel: string;
  instrumentType: string;
  instrumentLastDigits: string;
  merchantName: string | null;
  reference: string | null;
  availableBalanceMinor: number | null;
  descriptionRaw: string;
};

export type StatementImportRequest = {
  /** Phone v1 still accepts SBI savings; registry may add banks later. */
  sourceBankCode: string;
  accountId: string;
  statementFromEpochMs: number | null;
  statementToEpochMs: number | null;
  transactions: StatementImportTxn[];
  /** Card statements only; needs both period bounds. Saved on the phone with the import. */
  rewards?: StatementRewardsBody | null;
};

export type StatementImportMiss = {
  descriptionRaw: string;
  amountMinor: number;
  type: string;
  occurredAtEpochMs: number;
};

export type StatementImportResponse = {
  inserted: number;
  matched: number;
  skippedDuplicate: number;
  duplicateIds: string[];
  matchedIds: string[];
  missed: StatementImportMiss[];
};

export type SyncCategoryBudget = {
  categoryId: string;
  amountMinor: number;
  updatedAtEpochMs: number;
};

export type SyncBudgetsResponse = {
  items: SyncCategoryBudget[];
  monthSpendMinor?: number | null;
  remainingMinor?: number | null;
};

export type SyncBudgetsReplaceBody = {
  budgets: Array<{ categoryId: string; amountMinor: number }>;
};

export type SyncMerchantRule = {
  id: string;
  merchantContains: string;
  categoryId: string;
  updatedAtEpochMs: number;
};

export type SyncRulesResponse = {
  items: SyncMerchantRule[];
};

export type SyncRulesReplaceBody = {
  rules: Array<{ id: string; merchantContains: string; categoryId: string }>;
};

export type SyncLedgerCategory = {
  id: string;
  label: string;
  position: number;
  isBuiltIn: boolean;
  updatedAtEpochMs: number;
  /** One emoji for custom categories; built-ins are always null. */
  emoji?: string | null;
};

export type SyncCategoriesResponse = {
  items: SyncLedgerCategory[];
};

export type SyncCategoriesReplaceBody = {
  categories: Array<{
    id: string;
    label: string;
    position: number;
    isBuiltIn: boolean;
    /** Omit or null to keep the phone's emoji; "" clears it. */
    emoji?: string | null;
  }>;
};
