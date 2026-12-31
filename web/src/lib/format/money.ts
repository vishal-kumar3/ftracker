import { istYearMonth } from "../analytics/aggregates";

export function formatInrFromMinor(amountMinor: number, type: string): string {
  const sign: string = type === "CREDIT" ? "+" : type === "DEBIT" ? "−" : "";
  const major: number = Math.abs(amountMinor) / 100;
  return `${sign}₹${major.toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

export function formatInrMajor(amountMinor: number): string {
  const major: number = Math.abs(amountMinor) / 100;
  return `₹${major.toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

/** Whole rupees, matching the phone's per-day figures. */
export function formatInrWhole(amountMinor: number): string {
  return `₹${Math.round(Math.abs(amountMinor) / 100).toLocaleString("en-IN")}`;
}

export function formatOccurredAt(epochMs: number): string {
  return new Date(epochMs).toLocaleString("en-IN", {
    timeZone: "Asia/Kolkata",
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

/** "6:42 pm" in IST, for "Synced 6:42 pm". */
export function formatClockTime(epochMs: number): string {
  return new Date(epochMs).toLocaleTimeString("en-IN", {
    timeZone: "Asia/Kolkata",
    hour: "numeric",
    minute: "2-digit",
  });
}

export function formatDateOnly(epochMs: number): string {
  return new Date(epochMs).toLocaleDateString("en-IN", {
    timeZone: "Asia/Kolkata",
    day: "2-digit",
    month: "short",
    year: "numeric",
  });
}

/** Compact list timestamp: omit year when it matches the current year. */
export function formatOccurredCompact(epochMs: number, now: Date = new Date()): string {
  const date = new Date(epochMs);
  if (istYearMonth(date).year === istYearMonth(now).year) {
    return date.toLocaleString("en-IN", {
      timeZone: "Asia/Kolkata",
    day: "2-digit",
      month: "short",
      hour: "2-digit",
      minute: "2-digit",
    });
  }
  return date.toLocaleString("en-IN", {
    timeZone: "Asia/Kolkata",
    day: "2-digit",
    month: "short",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}
