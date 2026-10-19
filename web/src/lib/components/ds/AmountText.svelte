<script lang="ts">
  import { amountParts, type AmountTone } from "./logic";

  type Props = {
    amountMinor: number;
    tone: AmountTone;
    size: "hero" | "l" | "m" | "s";
    signed?: boolean;
    struck?: boolean;
    label?: string;
  };

  let { amountMinor, tone, size, signed = false, struck = false, label }: Props = $props();

  const parts = $derived(amountParts(amountMinor, tone, signed));
  const spoken: string = $derived(label ?? parts.label);
  const wholeClass: Record<Props["size"], string> = {
    hero: "text-money-hero",
    l: "text-money-l",
    m: "text-money-m",
    s: "text-money-s",
  };
  const centsClass: Record<Props["size"], string> = {
    hero: "text-money-cents",
    l: "text-title-m",
    m: "text-label-l",
    s: "text-label-s",
  };
</script>

<span class="amt {tone}" class:struck aria-label={spoken}>
  <span class="whole {wholeClass[size]}" aria-hidden="true">{parts.whole}</span><span
    class="cents {centsClass[size]}"
    aria-hidden="true">{parts.cents}</span>
</span>

<style>
  .amt { color: var(--c-money-debit); white-space: nowrap; }
  .credit { color: var(--c-money-credit); }
  .neutral { color: var(--c-text-primary); }
  .overdue { color: var(--c-status-overdue); }
  .cents { color: var(--c-text-tertiary); }
  .credit .cents { color: var(--c-money-credit); }
  .struck { text-decoration: line-through; }
</style>
