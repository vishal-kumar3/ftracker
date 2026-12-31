import { request, SyncApiError, type Session } from "../syncClient";
import { send } from "./common";

export type ExportPrivacy = "masked" | "full";

export type CsvFile = { fileName: string; csv: string };

export type CsvImportResult = {
  insertedTransactions: number;
  skippedTransactions: number;
  insertedUnmatchedAlerts: number;
  skippedUnmatchedAlerts: number;
};

export type PhoneSettings = { autoFileFamiliarSpends: boolean; dueRemindersEnabled: boolean };

/** The phone's limit for an uploaded ledger CSV. */
export const MAX_CSV_IMPORT_BYTES = 10 * 1024 * 1024;

async function fetchCsv(session: Session, path: string, fallbackName: string): Promise<CsvFile> {
  const res: Response = await fetch(`${session.baseUrl.replace(/\/$/, "")}${path}`, {
    headers: { Authorization: `Bearer ${session.pin}` },
  });
  if (!res.ok) {
    throw new SyncApiError(res.statusText, res.status);
  }
  const fileName = /filename="([^"]+)"/.exec(res.headers.get("Content-Disposition") ?? "")?.[1];
  return { fileName: fileName ?? fallbackName, csv: await res.text() };
}

/** `privacy: "full"` puts identifiers and bank text in the file: warn and confirm first, as the phone does. */
export function exportLedgerCsv(
  session: Session,
  options: { privacy?: ExportPrivacy; includePending?: boolean; includeUnmatched?: boolean } = {},
): Promise<CsvFile> {
  const query = new URLSearchParams({
    privacy: options.privacy ?? "masked",
    includePending: String(options.includePending ?? false),
    includeUnmatched: String(options.includeUnmatched ?? false),
  });
  return fetchCsv(session, `/api/v1/exports/ledger.csv?${query}`, "ftracker-ledger.csv");
}

export function exportCardStatementsCsv(session: Session, privacy: ExportPrivacy = "masked"): Promise<CsvFile> {
  return fetchCsv(session, `/api/v1/exports/card-statements.csv?privacy=${privacy}`, "ftracker-card-statements.csv");
}

/** Takes a Ftracker ledger export. Rows already on the phone are skipped. */
export function importLedgerCsv(session: Session, csv: string | Blob): Promise<CsvImportResult> {
  return request(session, "/api/v1/imports/ledger", {
    method: "POST",
    headers: { "Content-Type": "text/csv" },
    body: csv,
  });
}

export function fetchPhoneSettings(session: Session): Promise<PhoneSettings> {
  return request(session, "/api/v1/settings");
}

/** Sends only what changed. Turning reminders on here cannot ask for the phone's notification permission. */
export function updatePhoneSettings(session: Session, changes: Partial<PhoneSettings>): Promise<PhoneSettings> {
  return send(session, "PUT", "/api/v1/settings", changes);
}
