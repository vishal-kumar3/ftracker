export type SyncTransaction = {
  id: string;
  sourceBankCode: string | null;
  type: "DEBIT" | "CREDIT" | string;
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
};

export type SyncCursor = {
  updatedAtEpochMs: number;
  id: string;
};

export type SyncPage = {
  items: SyncTransaction[];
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
