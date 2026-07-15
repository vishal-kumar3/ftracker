import type { SyncAccount, SyncStatement } from "../api/types";

/** Matches mobile reminder offsets: due within 7 days is "due soon". */
export const DUE_SOON_WINDOW_MS: number = 7 * 24 * 60 * 60 * 1000;

export type DueGroupId = "overdue" | "due_soon" | "later" | "paid";

export type DueTimelineItem = {
  statement: SyncStatement;
  account: SyncAccount | null;
  group: DueGroupId;
  outstandingMinor: number;
};

export type DueTimelineGroup = {
  id: DueGroupId;
  label: string;
  items: DueTimelineItem[];
};

const GROUP_ORDER: DueGroupId[] = ["overdue", "due_soon", "later", "paid"];

const GROUP_LABELS: Record<DueGroupId, string> = {
  overdue: "Overdue",
  due_soon: "Due soon",
  later: "Later",
  paid: "Paid",
};

export function classifyDueGroup(
  status: string,
  dueDateEpochMs: number,
  nowEpochMs: number
): DueGroupId {
  if (status === "PAID") {
    return "paid";
  }
  if (status === "OVERDUE" || dueDateEpochMs < nowEpochMs) {
    return "overdue";
  }
  if (dueDateEpochMs <= nowEpochMs + DUE_SOON_WINDOW_MS) {
    return "due_soon";
  }
  return "later";
}

export function buildDueTimeline(
  statements: readonly SyncStatement[],
  accounts: readonly SyncAccount[],
  nowEpochMs: number = Date.now()
): DueTimelineGroup[] {
  const accountById = new Map(accounts.map((account) => [account.id, account]));
  const buckets: Record<DueGroupId, DueTimelineItem[]> = {
    overdue: [],
    due_soon: [],
    later: [],
    paid: [],
  };
  for (const statement of statements) {
    if (statement.deletedAtEpochMs !== null) {
      continue;
    }
    const group: DueGroupId = classifyDueGroup(
      statement.status,
      statement.dueDateEpochMs,
      nowEpochMs
    );
    buckets[group].push({
      statement,
      account: accountById.get(statement.accountId) ?? null,
      group,
      outstandingMinor: Math.max(0, statement.totalDueMinor - statement.paidMinor),
    });
  }
  for (const id of GROUP_ORDER) {
    buckets[id].sort((a, b) => a.statement.dueDateEpochMs - b.statement.dueDateEpochMs);
  }
  return GROUP_ORDER.map((id) => ({
    id,
    label: GROUP_LABELS[id],
    items: buckets[id],
  })).filter((group) => group.items.length > 0);
}

export function countNeedsAttentionDues(groups: readonly DueTimelineGroup[]): number {
  let count: number = 0;
  for (const group of groups) {
    if (group.id === "overdue" || group.id === "due_soon") {
      count += group.items.length;
    }
  }
  return count;
}
