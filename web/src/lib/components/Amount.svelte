<script lang="ts">
  import { formatInrFromMinor } from "../format/money";

  type Props = {
    amountMinor: number;
    type: string;
    emphasize?: boolean;
  };

  let { amountMinor, type, emphasize = false }: Props = $props();

  const label: string = $derived(formatInrFromMinor(amountMinor, type));
  const kind: string = $derived(type === "CREDIT" ? "credit" : type === "DEBIT" ? "debit" : "other");
</script>

<span
  class="amount tabular"
  class:emphasize
  data-kind={kind}
  aria-label="{type} {label}"
>
  {label}
</span>

<style>
  .amount {
    font-weight: 500;
    white-space: nowrap;
  }

  .amount.emphasize {
    font-size: 1.05rem;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  .amount[data-kind="credit"] {
    color: var(--c-status-success);
  }

  .amount[data-kind="debit"] {
    color: var(--c-text-primary);
  }
</style>
