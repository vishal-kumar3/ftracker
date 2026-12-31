/** India has no DST, so IST is a fixed +05:30 offset. */
const IST_OFFSET_MS: number = 5.5 * 60 * 60 * 1000;
export const DAY_MS: number = 24 * 60 * 60 * 1000;

const WEEKDAYS: readonly string[] = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
export const MONTH_NAMES: readonly string[] = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];

function istParts(epochMs: number): Date {
  return new Date(epochMs + IST_OFFSET_MS);
}

/** `YYYY-MM-DD` in IST. */
export function istDateKey(epochMs: number): string {
  return istParts(epochMs).toISOString().slice(0, 10);
}

/** `HH:mm` in IST. */
export function istTimeKey(epochMs: number): string {
  return istParts(epochMs).toISOString().slice(11, 16);
}

/** `YYYY-MM` in IST. */
export function istMonthKey(epochMs: number): string {
  return istDateKey(epochMs).slice(0, 7);
}

export function istDayOfMonth(epochMs: number): number {
  return istParts(epochMs).getUTCDate();
}

/** Epoch ms for an IST wall-clock `YYYY-MM-DD` + `HH:mm`. NaN when the inputs are not a valid date and time. */
export function istEpochMs(dateKey: string, timeKey: string): number {
  return Date.parse(`${dateKey}T${timeKey}:00+05:30`);
}

/** `Wednesday 30 December`, with `Today, ` in front for today's IST date. */
export function istDayLabel(epochMs: number, nowMs: number): string {
  const day: Date = istParts(epochMs);
  const text: string = `${WEEKDAYS[day.getUTCDay()]} ${day.getUTCDate()} ${MONTH_NAMES[day.getUTCMonth()]}`;
  return istDateKey(epochMs) === istDateKey(nowMs) ? `Today, ${text}` : text;
}

/** `December 2026` for a `YYYY-MM` key. */
export function monthTitle(monthKey: string): string {
  const [year, month] = monthKey.split("-").map(Number);
  return `${MONTH_NAMES[month - 1]} ${year}`;
}

export function shiftMonthKey(monthKey: string, delta: number): string {
  const [year, month] = monthKey.split("-").map(Number);
  const index: number = year * 12 + (month - 1) + delta;
  const nextYear: number = Math.floor(index / 12);
  const nextMonth: number = (index % 12) + 1;
  return `${nextYear}-${String(nextMonth).padStart(2, "0")}`;
}
