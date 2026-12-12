<script lang="ts">
  import type { CardStackRow } from "../analytics/cardMetrics";
  import { formatDateOnly, formatInrMajor } from "../format/money";
  import { hrefFor } from "../router";

  type Props = {
    row: CardStackRow;
    asLink?: boolean;
  };

  let { row, asLink = true }: Props = $props();

  function statusLabel(status: string | null): string {
    if (status === null) {
      return "";
    }
    return status.replaceAll("_", " ").toLowerCase();
  }

  const isCredit: boolean = $derived(row.account.kind === "CREDIT_CARD");
  const utilTone: "ok" | "warn" | "over" | null = $derived.by(() => {
    if (row.utilizationPct === null) {
      return null;
    }
    if (row.utilizationPct >= 90) {
      return "over";
    }
    if (row.utilizationPct >= 70) {
      return "warn";
    }
    return "ok";
  });
  const href: string = $derived(hrefFor({ name: "card", accountId: row.account.id }));
</script>

{#snippet body()}
  <div class="identity">
    <div class="title">
      <strong>{row.account.displayName}</strong>
      {#if row.account.lastDigits}
        <span class="digits tabular">••••{row.account.lastDigits}</span>
      {/if}
    </div>
    <span class="kind">
      {row.account.bankCode ?? row.account.kind.replaceAll("_", " ")}
    </span>
  </div>

  <dl class="metrics responsive-grid responsive-grid--metrics">
    {#if isCredit && row.account.creditLimitMinor !== null}
      <div>
        <dt>Limit</dt>
        <dd class="tabular">{formatInrMajor(row.account.creditLimitMinor)}</dd>
      </div>
    {/if}
    {#if row.outstandingMinor !== null}
      <div>
        <dt>Outstanding</dt>
        <dd class="tabular">{formatInrMajor(row.outstandingMinor)}</dd>
      </div>
    {/if}
    {#if row.availableMinor !== null}
      <div>
        <dt>Available</dt>
        <dd class="tabular">{formatInrMajor(row.availableMinor)}</dd>
      </div>
    {/if}
    {#if row.utilizationPct !== null}
      <div>
        <dt>Usage</dt>
        <dd class="tabular" class:warn={utilTone === "warn"} class:over={utilTone === "over"}>
          {row.utilizationPct}%
        </dd>
      </div>
    {/if}
    {#if row.isAboveUtilizationTarget && row.utilizationTargetPercent !== null}
      <div>
        <dt>Target</dt>
        <dd class="warn">Above your {row.utilizationTargetPercent}% target</dd>
      </div>
    {/if}
    <div>
      <dt>Spend MTD</dt>
      <dd class="tabular">{formatInrMajor(row.spendMtdMinor)}</dd>
    </div>
    {#if row.statementDateEpochMs !== null}
      <div>
        <dt>Billed</dt>
        <dd>{formatDateOnly(row.statementDateEpochMs)}</dd>
      </div>
    {/if}
    {#if row.nextDueEpochMs !== null}
      <div>
        <dt>Due</dt>
        <dd>
          {formatDateOnly(row.nextDueEpochMs)}
          {#if row.nextDueStatus}
            <span class="status">{statusLabel(row.nextDueStatus)}</span>
          {/if}
        </dd>
      </div>
    {/if}
  </dl>

  {#if row.utilizationPct !== null}
    <div
      class="bar"
      class:warn={utilTone === "warn"}
      class:over={utilTone === "over"}
      role="meter"
      aria-valuemin="0"
      aria-valuemax="100"
      aria-valuenow={row.utilizationPct}
      aria-label="Credit utilization {row.utilizationPct} percent"
    >
      <span style={`width: ${Math.min(100, row.utilizationPct)}%`}></span>
    </div>
  {/if}
{/snippet}

{#if asLink}
  <a class="tile panel" {href}>
    {@render body()}
  </a>
{:else}
  <div class="tile panel static">
    {@render body()}
  </div>
{/if}

<style>
  .tile {
    display: grid;
    gap: calc(var(--space) * 1.5);
    color: inherit;
    text-decoration: none;
    transition: border-color var(--ease), background-color var(--ease);
  }

  a.tile:hover {
    border-color: color-mix(in srgb, var(--c-accent-default) 35%, var(--c-border-subtle));
  }

  .identity {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space);
    justify-content: space-between;
    align-items: baseline;
  }

  .title {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 0.75);
    align-items: baseline;
  }

  .digits,
  .kind {
    color: var(--c-text-secondary);
    font-size: 0.85rem;
  }

  .kind {
    text-transform: lowercase;
  }

  .metrics {
    margin: 0;
  }

  dt {
    margin: 0 0 calc(var(--space) * 0.25);
    color: var(--c-text-secondary);
    font-size: 0.75rem;
  }

  dd {
    margin: 0;
    font-size: 0.95rem;
  }

  dd.warn {
    color: var(--c-status-warning);
  }

  dd.over {
    color: var(--c-status-overdue);
  }

  .status {
    display: inline-block;
    margin-left: calc(var(--space) * 0.5);
    color: var(--c-text-secondary);
    font-size: 0.8rem;
    text-transform: capitalize;
  }

  .bar {
    height: 6px;
    background: var(--c-border-subtle);
    border-radius: 999px;
    overflow: hidden;
  }

  .bar span {
    display: block;
    height: 100%;
    background: var(--c-accent-default);
  }

  .bar.warn span {
    background: var(--c-status-warning);
  }

  .bar.over span {
    background: var(--c-status-overdue);
  }
</style>
