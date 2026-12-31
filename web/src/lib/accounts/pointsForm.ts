import type { RewardKind, RewardEntryCreateRequest } from "../api/types";
import { istDayStartMs } from "../analytics/aggregates";

export const POINT_KINDS: readonly { value: RewardKind; label: string }[] = [
  { value: "EARNED", label: "Earned" },
  { value: "REDEEMED", label: "Redeemed" },
  { value: "EXPIRED", label: "Expired" },
  { value: "BALANCE", label: "Statement balance" },
];

export type PointsEntryInput = {
  accountId: string;
  kind: RewardKind;
  pointsText: string;
  /** yyyy-mm-dd in Asia/Kolkata. */
  dateText: string;
  note: string;
};

export type PointsEntryResult = { request: RewardEntryCreateRequest | null; error: string | null };

/**
 * Points are whole numbers up to 100,000,000 (a statement balance may be 0). The date is an IST
 * calendar day that is not in the future. Today keeps the current time so same-day entries stay in order.
 */
export function parsePointsEntry(input: PointsEntryInput, nowMs: number = Date.now()): PointsEntryResult {
  const min: number = input.kind === "BALANCE" ? 0 : 1;
  const raw: string = input.pointsText.trim();
  const points: number = Number(raw);
  if (!/^\d+$/.test(raw) || points < min || points > 100_000_000) {
    return { request: null, error: `Enter whole points from ${min} to 100,000,000.` };
  }
  const dateText: string = input.dateText.trim();
  const match: RegExpExecArray | null = /^(\d{4})-(\d{2})-(\d{2})$/.exec(dateText);
  if (match === null) {
    return { request: null, error: "Enter a date." };
  }
  if (dateText > istToday(new Date(nowMs))) {
    return { request: null, error: "Pick a date that is today or earlier." };
  }
  const occurredAtEpochMs: number =
    dateText === istToday(new Date(nowMs))
      ? nowMs
      : istDayStartMs(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
  const note: string = input.note.trim();
  return {
    request: {
      accountId: input.accountId,
      kind: input.kind,
      points,
      occurredAtEpochMs,
      note: note === "" ? null : note,
    },
    error: null,
  };
}

/** Today's date in Asia/Kolkata as yyyy-mm-dd, for the date field's default. */
export function istToday(now: Date = new Date()): string {
  return now.toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });
}
