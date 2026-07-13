<script lang="ts">
  import { formatInrFromMinor } from "../format/money";

  type Props = {
    amountMinor: number;
    type: string;
  };

  let { amountMinor, type }: Props = $props();

  const label: string = $derived(formatInrFromMinor(amountMinor, type));
  const kind: string = $derived(type === "CREDIT" ? "credit" : type === "DEBIT" ? "debit" : "other");
</script>

<span class="amount tabular" data-kind={kind} aria-label="{type} {label}">
  {label}
</span>

<style>
  .amount {
    font-weight: 500;
    white-space: nowrap;
  }

  .amount[data-kind="credit"] {
    color: var(--success);
  }

  .amount[data-kind="debit"] {
    color: var(--brand-on-surface);
  }
</style>
