<script lang="ts">
  import type { SyncTransaction } from "../../api/types";
  import { formatClockTime, formatInrWhole } from "../../format/money";
  import { categoryVisual } from "../ds/logic";
  import Icon from "../ds/Icon.svelte";
  import { labelCategory } from "../../categories";
  import { ledger } from "../../store/ledger.svelte";
  import { KIND_LABELS, kindOf } from "../../spends/kindOfMoney";

  type Props = {
    row: SyncTransaction;
    active: boolean;
    open: boolean;
    checked: boolean;
    onopen: () => void;
    ontoggle: (event: Event, shift: boolean) => void;
  };

  let { row, active, open, checked, onopen, ontoggle }: Props = $props();

  const isCredit: boolean = $derived(row.type === "CREDIT");
  const visual = $derived(categoryVisual(row.categoryId));
  const categoryText: string = $derived(
    row.categoryId === null ? "Choose category" : labelCategory(row.categoryId, ledger.categories),
  );
  const kindText: string | null = $derived.by(() => {
    const kind = kindOf(row);
    return kind === "everyday" || kind === "income" ? null : KIND_LABELS[kind];
  });
  const merchant: string = $derived(row.merchantName?.trim() || "Unnamed spend");
  const accountText: string = $derived(ledger.accountName(row.accountId) ?? "Cash");
  const amountText: string = $derived(
    `${isCredit ? "+" : ""}${formatInrWhole(row.amountMinor)}`,
  );
</script>

<li class="row" class:active class:open class:checked data-spend-id={row.id}>
  <label class="check">
    <input
      type="checkbox"
      checked={checked}
      aria-label={`Select ${merchant}`}
      onclick={(event: MouseEvent) => ontoggle(event, event.shiftKey)}
    />
  </label>
  <button type="button" class="open" aria-current={open ? "true" : undefined} onclick={onopen}>
    <span class="glyph" style:color={visual.fg} style:background={visual.bg} aria-hidden="true">
      <Icon name={visual.icon} size="sm" />
    </span>
    <span class="name">
      <span class="merchant">{merchant}</span>
      <span class="sub">{formatClockTime(row.occurredAtEpochMs)}{kindText ? `, ${kindText.toLowerCase()}` : ""}</span>
    </span>
    <span class="cat" class:uncategorised={row.categoryId === null}>{categoryText}</span>
    <span class="acct">{accountText}</span>
    <span class="amt" class:credit={isCredit}>{amountText}</span>
  </button>
</li>

<style>
  .row {
    display: grid;
    grid-template-columns: var(--space-32) minmax(0, 1fr);
    align-items: center;
    border-top: 1px solid var(--v3-line-soft);
  }

  .row:first-child {
    border-top: 0;
  }

  .row.active .open {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: -2px;
  }

  .row.open .open {
    background: var(--v3-surface-3);
  }

  .check {
    display: grid;
    place-items: center;
    padding-left: var(--space-8);
  }

  .check input {
    width: var(--space-16);
    height: var(--space-16);
    margin: 0;
    accent-color: var(--v3-action-fill);
    cursor: pointer;
  }

  .open {
    display: grid;
    grid-template-columns: var(--space-40) minmax(0, 1.4fr) minmax(0, 1fr) minmax(0, 1fr) auto;
    align-items: center;
    gap: var(--space-12);
    width: 100%;
    min-height: var(--space-48);
    padding: var(--space-8) var(--space-16) var(--space-8) var(--space-8);
    border: 0;
    background: transparent;
    color: var(--v3-text-1);
    font: inherit;
    text-align: left;
    cursor: pointer;
  }

  .open:hover {
    background: var(--v3-surface-2);
  }

  .glyph {
    display: grid;
    place-items: center;
    width: var(--space-40);
    height: var(--space-40);
    border-radius: var(--radius-full);
  }

  .name {
    display: grid;
    min-width: 0;
  }

  .merchant,
  .cat,
  .acct {
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }

  .merchant {
    font: var(--v3-type-body-l);
  }

  .sub,
  .acct {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .cat {
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .cat.uncategorised {
    color: var(--c-status-warning);
    text-decoration: underline;
    text-underline-offset: var(--space-4);
  }

  .amt {
    font: var(--v3-type-body-l);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }

  .amt.credit {
    color: var(--c-money-credit);
  }

  @media (max-width: 640px) {
    .open {
      grid-template-columns: var(--space-40) minmax(0, 1fr) auto;
    }

    .cat,
    .acct {
      display: none;
    }
  }
</style>
