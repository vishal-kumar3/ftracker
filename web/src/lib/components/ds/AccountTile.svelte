<script lang="ts">
  import { formatInrMajor } from "../../format/money";
  import AmountText from "./AmountText.svelte";
  import BankMark from "./BankMark.svelte";
  import Button from "./Button.svelte";
  import Pill from "./Pill.svelte";
  import { budgetProgress, type StatusTone } from "./logic";

  type State = "upcoming" | "dueSoon" | "overdue" | "paid" | "needsLimit";

  type Props = {
    state: State;
    bankCode: string | null;
    name: string;
    subtitle: string;
    statusText: string;
    dueMinor: number;
    minLine?: string;
    usedMinor: number;
    limitMinor: number | null;
    onmarkpaid?: (event: MouseEvent) => void;
    onundopaid?: (event: MouseEvent) => void;
    onaddlimit?: (event: MouseEvent) => void;
    ondetails?: (event: MouseEvent) => void;
  };

  let {
    state,
    bankCode,
    name,
    subtitle,
    statusText,
    dueMinor,
    minLine,
    usedMinor,
    limitMinor,
    onmarkpaid,
    onundopaid,
    onaddlimit,
    ondetails,
  }: Props = $props();

  const pillTone: StatusTone = $derived(
    state === "overdue" ? "overdue" : state === "needsLimit" ? "accent" : state === "paid" ? "neutral" : "warning",
  );
  const amountTone = $derived(state === "overdue" ? "overdue" : state === "paid" ? "neutral" : "debit");
  const progress = $derived(
    limitMinor !== null && limitMinor > 0 && state !== "needsLimit" ? budgetProgress(usedMinor, limitMinor) : null,
  );
  const width: number = $derived(progress === null ? 0 : Math.min(100, progress.percent));
  const usedText: string = $derived(
    progress === null ? "" : `${formatInrMajor(usedMinor)} used / of ${formatInrMajor(limitMinor ?? 0)} limit`,
  );
</script>

<article class="tile" class:overdue={state === "overdue"}>
  <header class="head">
    <BankMark {bankCode} size="md" />
    <div class="who">
      <h3 class="text-title-s">{name}</h3>
      <p class="sub text-body-s">{subtitle}</p>
    </div>
    <Pill tone={pillTone} label={statusText} />
  </header>
  <AmountText amountMinor={dueMinor} tone={amountTone} size="l" struck={state === "paid"} />
  {#if minLine}<p class="sub text-body-s">{minLine}</p>{/if}
  {#if state === "needsLimit"}
    <p class="prompt text-body-m">Add a credit limit to see what is available.</p>
  {:else if progress}
    <div class="track" aria-hidden="true">
      <span class="fill" class:hot={state === "overdue"} style:width="{width}%"></span>
    </div>
    <p class="used text-body-s">{usedText}</p>
  {/if}
  <div class="actions">
    {#if state === "paid"}
      <Button variant="secondary" size="m" onclick={onundopaid}>Undo paid</Button>
    {:else if state === "needsLimit"}
      <Button size="m" onclick={onaddlimit}>Add limit</Button>
      <Button variant="secondary" size="m" onclick={ondetails}>Details</Button>
    {:else}
      <Button size="m" onclick={onmarkpaid}>Mark paid</Button>
      <Button variant="secondary" size="m" onclick={ondetails}>Details</Button>
    {/if}
  </div>
</article>

<style>
  .tile {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: var(--space-12);
    padding: var(--space-20);
    border: 1px solid var(--c-border-subtle);
    border-radius: var(--radius-lg);
    background: var(--c-surface-raised);
    color: var(--c-text-primary);
  }
  .overdue { border: var(--comp-stroke-alert) solid var(--c-status-overdue); }
  .head { display: flex; align-items: center; gap: var(--space-12); width: 100%; }
  .who { flex: 1; min-width: 0; }
  h3, .sub, .prompt, .used { margin: 0; }
  .sub, .used { color: var(--c-text-tertiary); }
  .prompt { color: var(--c-accent-on-subtle); }
  .track {
    width: 100%;
    height: var(--comp-bar);
    border-radius: var(--radius-full);
    background: var(--c-surface-sunken);
    overflow: hidden;
  }
  .fill { display: block; height: 100%; background: var(--c-accent-default); }
  .hot { background: var(--c-status-overdue); }
  .actions { display: flex; flex-wrap: wrap; gap: var(--space-8); }
</style>
