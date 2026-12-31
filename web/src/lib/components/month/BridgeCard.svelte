<script lang="ts">
  import { effectiveSpendChoice, resolveSpendChoice, periodLabel, scopeLabel, scopeRows, type SpendChoice } from "../../analytics/spendChoice";
  import { applyMoneyKindCorrection, computeBridge, type BridgeLine } from "../../analytics/spendBridge";
  import { INVESTMENT, ONE_OFF, OWN_TRANSFER, SPLIT_PAYBACK, istDayStartMs } from "../../analytics/aggregates";
  import type { SpendPeriod } from "../../analytics/spendComparison";
  import { formatDateOnly, formatInrMajor } from "../../format/money";
  import type { SyncAccount, SyncStatement, SyncTransaction } from "../../api/types";

  type Props = {
    periodOverride?: SpendPeriod;
    rows: readonly SyncTransaction[];
    accounts: readonly SyncAccount[];
    statements: readonly SyncStatement[];
    choice: SpendChoice;
    nowMs: number;
    onChange: (next: SpendChoice) => void;
    onSetTags: (id: string, note: string | null, tags: string[]) => void;
  };

  let { rows, accounts, statements, choice, nowMs, onChange, onSetTags, periodOverride }: Props = $props();

  const eff = $derived(effectiveSpendChoice(choice, accounts, statements));
  const active = $derived(eff.choice);
  const resolved = $derived(resolveSpendChoice(active, nowMs, eff.statementDay, periodOverride));
  const label = $derived(periodLabel(resolved.period, nowMs, scopeLabel(active.scope, eff.account?.displayName ?? null)));
  const startMs = $derived(isoStart(resolved.period.startDate));
  const endMs = $derived(isoStart(resolved.period.endDateExclusive));
  const bridge = $derived(
    computeBridge(scopeRows(rows, active.scope), startMs, endMs, active.hideInvestments)
  );

  function isoStart(iso: string): number {
    const [y, m, d] = iso.split("-").map(Number);
    return istDayStartMs(y, m - 1, d);
  }

  type Line = { line: BridgeLine; label: string; minor: number; sign: string; strong: boolean; show: boolean };
  const lines = $derived<Line[]>([
    { line: "money_out", label: "Money out of your accounts", minor: bridge.moneyOutMinor, sign: "", strong: false, show: true },
    { line: "own_transfer", label: "Moved to your own accounts or savings", minor: bridge.ownTransferMinor, sign: "−", strong: false, show: bridge.ownTransferMinor > 0 },
    { line: "bill_payment", label: "Card bill payments (purchases are already counted on the cards)", minor: bridge.billPaymentMinor, sign: "−", strong: false, show: bridge.billPaymentMinor > 0 },
    {
      line: "investment",
      label: bridge.investmentsHidden ? "Investments (hidden from spend)" : "Investments",
      minor: bridge.investmentMinor,
      sign: bridge.investmentsHidden ? "−" : "",
      strong: false,
      show: bridge.investmentMinor > 0,
    },
    { line: "gross", label: "Gross spend", minor: bridge.grossMinor, sign: "=", strong: true, show: true },
    { line: "refund", label: "Refunds", minor: bridge.refundMinor, sign: "−", strong: false, show: bridge.refundMinor > 0 },
    { line: "cashback", label: "Cashback credited", minor: bridge.cashbackMinor, sign: "−", strong: false, show: bridge.cashbackMinor > 0 },
    { line: "split_payback", label: "Friends paid back their share", minor: bridge.splitPaybackMinor, sign: "−", strong: false, show: bridge.splitPaybackMinor > 0 },
    { line: "net", label: "Net spend", minor: bridge.netMinor, sign: "=", strong: true, show: true },
    { line: "one_off", label: "Of which one-offs", minor: bridge.oneOffMinor, sign: "", strong: false, show: bridge.oneOffMinor > 0 },
    { line: "everyday", label: "Everyday spend", minor: bridge.everydayMinor, sign: "=", strong: true, show: true },
  ]);

  let open = $state<BridgeLine | null>(null);
  let editing = $state<string | null>(null);

  const openRows = $derived(
    open === null ? [] : [...bridge.rows[open]].sort((a, b) => b.occurredAtEpochMs - a.occurredAtEpochMs)
  );

  const KIND_LABELS: Record<string, string> = {
    [OWN_TRANSFER]: "Moved to my own account or savings",
    [INVESTMENT]: "Investment",
    [SPLIT_PAYBACK]: "A friend paying back their share",
    [ONE_OFF]: "One-off (kept out of everyday spend)",
  };

  function kindsFor(row: SyncTransaction): string[] {
    return row.type === "CREDIT" ? [SPLIT_PAYBACK] : [OWN_TRANSFER, INVESTMENT, ONE_OFF];
  }

  function isOneOffRow(row: SyncTransaction): boolean {
    return bridge.rows.one_off.some((r) => r.id === row.id);
  }

  function isChecked(row: SyncTransaction, kind: string): boolean {
    return kind === ONE_OFF ? isOneOffRow(row) : (row.tags ?? []).includes(kind);
  }

  function toggle(row: SyncTransaction, kind: string, checked: boolean): void {
    const kinds: string[] = kindsFor(row);
    const selected = new Set(kinds.filter((k) => (k === kind ? checked : isChecked(row, k))));
    // Only the one-off box itself changes the one-off state; an auto flag is not pinned by another kind.
    onSetTags(
      row.id,
      row.note ?? null,
      applyMoneyKindCorrection(row.tags ?? [], selected, isOneOffRow(row), kind === ONE_OFF)
    );
  }

  function setHide(hide: boolean): void {
    onChange({ ...active, hideInvestments: hide });
  }
</script>

<section class="card" aria-label="How your spend adds up">
  <h2 class="headline">How your spend adds up</h2>
  <p class="sub">
    {label}. Net spend is {formatInrMajor(bridge.netMinor)}. Everyday spend, without one-offs, is
    {formatInrMajor(bridge.everydayMinor)}. Select a line to see its transactions.
  </p>
  <table class="bridge">
    <caption class="sr-only">Money out to everyday spend for {label}</caption>
    <tbody>
      {#each lines.filter((l) => l.show) as l (l.line)}
        <tr class:strong={l.strong}>
          <th scope="row">
            <button type="button" class="line" aria-expanded={open === l.line} onclick={() => (open = open === l.line ? null : l.line)}>
              {l.label}
            </button>
          </th>
          <td class="tabular">{l.sign}{formatInrMajor(l.minor)}</td>
        </tr>
      {/each}
    </tbody>
  </table>

  {#if open !== null}
    {#if openRows.length === 0}
      <p class="sub">No transactions on this line.</p>
    {:else}
      <ul class="rows">
        {#each openRows as row (row.id)}
          <li>
            <span>{formatDateOnly(row.occurredAtEpochMs)} · {row.merchantName ?? "Unknown merchant"}</span>
            <span class="tabular">{row.type === "CREDIT" ? "+" : ""}{formatInrMajor(row.amountMinor)}</span>
            <button type="button" class="link" onclick={() => (editing = editing === row.id ? null : row.id)}>
              {editing === row.id ? "Done" : "Correct"}
            </button>
            {#if editing === row.id}
              <fieldset class="kinds">
                <legend class="sr-only">Money kind</legend>
                {#each kindsFor(row) as kind (kind)}
                  <label>
                    <input type="checkbox" checked={isChecked(row, kind)} onchange={(e) => toggle(row, kind, e.currentTarget.checked)} />
                    {KIND_LABELS[kind]}
                  </label>
                {/each}
                {#if isOneOffRow(row) && !(row.tags ?? []).includes(ONE_OFF)}
                  <p class="sub">Flagged as a one-off because it is large for this scope. Untick it to say “Not a one-off”.</p>
                {/if}
              </fieldset>
            {/if}
          </li>
        {/each}
      </ul>
    {/if}
  {/if}

  <label class="hide">
    <input type="checkbox" checked={active.hideInvestments} onchange={(e) => setHide(e.currentTarget.checked)} />
    Hide investments from spend
  </label>
  <p class="sub">Off by default. Applies to your total, comparison and this table.</p>
  <p class="honest">Counts reviewed spends only. Points are an estimate and never reduce spend.</p>
</section>

<style>
  .card { display: grid; gap: var(--space-12); padding: var(--space-24); border-radius: var(--radius-lg); background: var(--v3-surface-1); }
  .headline { margin: 0; font: var(--v3-type-title-m); }
  .sub, .honest { margin: 0; color: var(--v3-text-2); font: var(--v3-type-body-s); }
  .bridge { width: 100%; border-collapse: collapse; }
  .bridge th { text-align: left; font-weight: 400; }
  .bridge td { text-align: right; }
  .bridge tr { border-top: 1px solid var(--v3-line-soft); }
  .strong th, .strong td { font-weight: 600; }
  .line { background: none; border: 0; padding: var(--space-12) 0; font: inherit; color: inherit; text-align: left; cursor: pointer; min-height: var(--space-48); }
  .rows { list-style: none; margin: 0; padding: 0; }
  .rows li { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--space-8); padding: var(--space-8) 0; }
  .kinds { flex-basis: 100%; border: 0; padding: 0; margin: 0; display: grid; gap: var(--space-4); }
  .hide { display: flex; gap: var(--space-8); align-items: center; min-height: var(--space-48); }
  .link { background: none; border: 0; color: inherit; text-decoration: underline; cursor: pointer; font: inherit; min-height: var(--space-48); }
  .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
</style>
