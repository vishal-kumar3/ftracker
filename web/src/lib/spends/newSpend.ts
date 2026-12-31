import type { CreateTransactionRequest, SyncAccount } from "../api/types";
import { MAX_TAGS, normalizeTags } from "../transactions/tags";
import { istDateKey, istEpochMs } from "./istTime";

export type SpendSegment = "spent" | "received" | "moved";
export type ReceivedKind = "friend" | "refund" | "income";

export type NewSpend = {
  segment: SpendSegment;
  receivedKind: ReceivedKind;
  amountMinor: number;
  merchant: string;
  categoryId: string;
  accountId: string;
  transferAccountId: string;
  /** IST `YYYY-MM-DD`. */
  date: string;
  channel: string;
  note: string;
  tagsText: string;
};

const RECEIVED_TAGS: Record<ReceivedKind, string[]> = { friend: ["split_payback"], refund: ["refund"], income: [] };

/** The phone's Add form rules (`AddTransactionViewModel.save`). A string is what to fix. */
export function newSpendBody(
  form: NewSpend,
  accounts: readonly SyncAccount[],
  nowMs: number,
): (CreateTransactionRequest & { transferCounterpartyAccountId?: string }) | string {
  const isMove: boolean = form.segment === "moved";
  if (isMove && (form.accountId === "" || form.transferAccountId === "" || form.accountId === form.transferAccountId)) {
    return "Pick two different accounts to move money between.";
  }
  if (form.date > istDateKey(nowMs)) return "Choose today or an earlier date.";
  const typed: string[] = form.tagsText.split(",").map((tag) => tag.trim()).filter((tag) => tag !== "");
  const kindTags: string[] =
    form.segment === "received" ? RECEIVED_TAGS[form.receivedKind] : isMove ? ["own_transfer"] : [];
  if (typed.some((tag) => tag.length > 32) || new Set([...kindTags, ...typed].map((tag) => tag.toLowerCase())).size > MAX_TAGS) {
    return `Use up to ${MAX_TAGS} tags of 32 characters or fewer.`;
  }
  const account: SyncAccount | undefined = accounts.find((row) => row.id === form.accountId);
  const name: string = form.merchant.trim();
  const note: string = form.note.trim();
  return {
    amountMinor: form.amountMinor,
    merchantName: isMove || name === "" ? null : name,
    type: form.segment === "spent" ? "DEBIT" : isMove ? "TRANSFER" : "CREDIT",
    channel: form.channel,
    accountId: account?.id ?? null,
    instrumentLastDigits: account?.lastDigits ?? null,
    ...(isMove ? { transferCounterpartyAccountId: form.transferAccountId } : {}),
    categoryId: form.segment === "spent" ? form.categoryId || null : isMove ? "transfer" : "income",
    note: note === "" ? null : note,
    tags: normalizeTags([...kindTags, ...typed]),
    occurredAtEpochMs: form.date === istDateKey(nowMs) ? nowMs : istEpochMs(form.date, "12:00"),
  };
}
