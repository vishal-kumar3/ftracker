import type { SyncTransaction } from "../api/types";
import { parseRupeesToMinor } from "../format/parseAmount";
import type { TransactionEdit } from "../api/parity/spends";
import { MAX_TAGS, normalizeTags } from "../transactions/tags";
import { istDateKey, istEpochMs, istTimeKey } from "./istTime";

export const CHANNELS: readonly string[] = ["UPI", "IMPS", "NEFT", "RTGS", "ATM", "POS", "CARD", "ONLINE", "WALLET", "UNKNOWN"];

export type SpendDraft = {
  amount: string;
  merchant: string;
  /** IST `YYYY-MM-DD`. */
  date: string;
  /** IST `HH:mm`. */
  time: string;
  type: string;
  channel: string;
  /** Empty string means no account. */
  accountId: string;
  /** Only used with TRANSFER. Empty string means none. */
  transferAccountId: string;
  digits: string;
  /** Empty string means uncategorised. */
  categoryId: string;
  note: string;
  tags: string[];
};

export type DraftField = "amount" | "date" | "time" | "digits" | "note" | "tags";
export type DraftErrors = Partial<Record<DraftField, string>>;

export const MAX_NOTE_LENGTH: number = 500;
const MAX_TAG_LENGTH: number = 32;

export function draftFromRow(row: SyncTransaction): SpendDraft {
  return {
    amount: (row.amountMinor / 100).toFixed(2),
    merchant: row.merchantName ?? "",
    date: istDateKey(row.occurredAtEpochMs),
    time: istTimeKey(row.occurredAtEpochMs),
    type: row.type,
    channel: row.channel,
    accountId: row.accountId ?? "",
    transferAccountId: row.transferCounterpartyAccountId ?? "",
    digits: row.instrumentLastDigits ?? "",
    categoryId: row.categoryId ?? "",
    note: row.note ?? "",
    tags: [...(row.tags ?? [])],
  };
}

export type CheckedDraft = {
  errors: DraftErrors;
  amountMinor: number;
  occurredAtEpochMs: number;
};

/** Same messages as the phone's edit form. A date after today (IST) is refused. */
export function checkDraft(draft: SpendDraft, nowMs: number): CheckedDraft {
  const errors: DraftErrors = {};
  const amountMinor: number = parseRupeesToMinor(draft.amount) ?? 0;
  if (amountMinor === 0) {
    errors.amount = "Enter an amount above zero, with up to 2 decimals.";
  }
  const dateValid: boolean = /^\d{4}-\d{2}-\d{2}$/.test(draft.date) && !Number.isNaN(Date.parse(draft.date));
  if (!dateValid) {
    errors.date = "Enter a date like 30 Dec 2026.";
  } else if (draft.date > istDateKey(nowMs)) {
    errors.date = "Choose today or an earlier date.";
  }
  const timeValid: boolean = /^\d{2}:\d{2}$/.test(draft.time) && Number(draft.time.slice(0, 2)) < 24 && Number(draft.time.slice(3)) < 60;
  if (!timeValid) {
    errors.time = "Enter a time, like 1:10 pm.";
  }
  const occurredAtEpochMs: number = dateValid && timeValid ? istEpochMs(draft.date, draft.time) : NaN;
  const digits: string = draft.digits.trim();
  if (digits !== "" && !/^\d{3,6}$/.test(digits)) {
    errors.digits = "Enter 3 to 6 numbers.";
  }
  if (draft.note.trim().length > MAX_NOTE_LENGTH) {
    errors.note = `Keep the note to ${MAX_NOTE_LENGTH} characters.`;
  }
  if (draft.tags.length > MAX_TAGS) {
    errors.tags = `Use up to ${MAX_TAGS} tags.`;
  } else if (draft.tags.some((tag: string): boolean => tag.trim().length > MAX_TAG_LENGTH)) {
    errors.tags = `Keep each tag to ${MAX_TAG_LENGTH} characters.`;
  }
  return { errors, amountMinor, occurredAtEpochMs };
}

export type OpenDraft = {
  /** The row the form was filled from: a save is based on this version, never on a later one. */
  base: SyncTransaction;
  draft: SpendDraft;
  tagsText: string;
};

export function openDraft(row: SyncTransaction): OpenDraft {
  return { base: row, draft: draftFromRow(row), tagsText: normalizeTags(row.tags ?? []).join(", ") };
}

/** Null while the form still matches the row; otherwise the form refilled from the changed row. */
export function refreshedDraft(open: OpenDraft, row: SyncTransaction): OpenDraft | null {
  const same: boolean = open.base.id === row.id && open.base.updatedAtEpochMs === row.updatedAtEpochMs;
  return same ? null : openDraft(row);
}

export function hasDraftErrors(errors: DraftErrors): boolean {
  return Object.keys(errors).length > 0;
}

/** The whole PUT body. Fields the form does not show (counterparty, creditLimit) are left to the phone. */
export function editFromDraft(row: SyncTransaction, draft: SpendDraft, checked: CheckedDraft): TransactionEdit {
  const merchant: string = draft.merchant.trim();
  const note: string = draft.note.trim();
  const digits: string = draft.digits.trim();
  const isTransfer: boolean = draft.type === "TRANSFER";
  return {
    amountMinor: checked.amountMinor,
    merchantName: merchant === "" ? null : merchant,
    type: draft.type as TransactionEdit["type"],
    channel: draft.channel,
    instrumentLastDigits: digits === "" ? null : digits,
    accountId: draft.accountId === "" ? null : draft.accountId,
    transferCounterpartyAccountId: isTransfer && draft.transferAccountId !== "" ? draft.transferAccountId : null,
    note: note === "" ? null : note,
    tags: normalizeTags(draft.tags),
    categoryId: draft.categoryId === "" ? null : draft.categoryId,
    occurredAtEpochMs: checked.occurredAtEpochMs,
    /** The version this form was filled from; the client turns it into the write stamp. */
    updatedAtEpochMs: row.updatedAtEpochMs,
  };
}
