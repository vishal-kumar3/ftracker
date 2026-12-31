<script lang="ts">
  import type { TeachSlot, UnreadableAlert } from "../../api/parity/alerts";
  import { inbox } from "../../inbox/inbox.svelte";
  import { TEACH_SLOT_LABEL, TEACH_SLOTS, teachSpans } from "../../inbox/inboxLogic";
  import Button from "../ds/Button.svelte";
  import Segmented from "../ds/Segmented.svelte";
  import SidePanel from "../ds/SidePanel.svelte";

  type Props = { alert: UnreadableAlert };

  let { alert }: Props = $props();

  let assignments: Partial<Record<TeachSlot, number>> = $state({});
  let activeSlot: TeachSlot = $state("AMOUNT");
  let seeded: boolean = $state(false);
  let saving: boolean = $state(false);
  let copied: string | null = $state(null);

  const slotOptions = TEACH_SLOTS.map((slot) => ({ value: slot, label: TEACH_SLOT_LABEL[slot] }));
  const plan = $derived(teachSpans(assignments, alert.tokens));
  const slotOf = (index: number): TeachSlot | undefined =>
    TEACH_SLOTS.find((slot) => assignments[slot] === index);

  $effect(() => {
    if (seeded) return;
    seeded = true;
    const direction: number | null = alert.suggestedDirectionIndex ?? null;
    assignments = {
      ...(alert.suggestedAmountIndex === null ? {} : { AMOUNT: alert.suggestedAmountIndex }),
      ...(direction === null ? {} : { DIRECTION: direction }),
    };
  });

  function tapToken(index: number): void {
    const next: Partial<Record<TeachSlot, number>> = { ...assignments };
    for (const slot of TEACH_SLOTS) {
      if (next[slot] === index) delete next[slot];
    }
    if (slotOf(index) === undefined) next[activeSlot] = index;
    assignments = next;
  }

  async function save(approve: boolean): Promise<void> {
    if (plan.missing.length > 0 || saving) return;
    saving = true;
    await inbox.teach(alert, plan.spans, approve);
    saving = false;
  }

  async function copySample(): Promise<void> {
    const sample: string | null = await inbox.sampleFor(alert, plan.spans);
    if (sample === null) return;
    try {
      await navigator.clipboard.writeText(sample);
      copied = "Copied a made-up sample.";
    } catch {
      copied = sample;
    }
  }
</script>

<SidePanel open title="Teach the parser" onclose={() => inbox.close()}>
  <div class="teach">
    <p class="text-body-m">{alert.title || alert.sourceBankCode || "Alert we could not read"}</p>

    {#if !alert.isTeachable}
      <p class="text-body-s" role="status">
        {alert.blockedReason === "foreign_amount"
          ? "This alert only has a foreign amount, so it cannot be taught yet."
          : "This alert cannot be taught. Set it aside, or check it on your phone."}
      </p>
    {:else}
      <p class="text-body-s">Tap the parts of the alert. Pick a slot first.</p>
      <Segmented label="Slot" options={slotOptions} value={activeSlot} onchange={(next) => (activeSlot = next)} />

      <div class="tokens" role="group" aria-label="Alert words">
        {#each alert.tokens as token, index (index)}
          {@const slot = slotOf(index)}
          <button
            type="button"
            class="token text-body-m"
            class:is-marked={slot !== undefined}
            aria-pressed={slot !== undefined}
            onclick={() => tapToken(index)}
          >
            {token.text}
            {#if slot}<span class="tag text-label-s">{TEACH_SLOT_LABEL[slot]}</span>{/if}
          </button>
        {/each}
      </div>

      {#if plan.missing.length > 0}
        <p class="text-body-s" role="status">
          Mark {plan.missing.map((slot) => TEACH_SLOT_LABEL[slot].toLowerCase()).join(" and ")} to continue.
        </p>
      {/if}
      {#if copied}<p class="text-body-s" role="status">{copied}</p>{/if}
    {/if}

    <div class="secondary">
      {#if alert.isTeachable}
        <Button variant="ghost" size="m" onclick={() => void copySample()}>Copy a made-up sample</Button>
      {/if}
      <Button variant="danger" size="m" onclick={() => { inbox.close(); void inbox.dismissUnreadable(alert); }}>
        Not a transaction
      </Button>
    </div>
  </div>

  {#snippet footer()}
    <Button variant="secondary" size="m" disabled={!alert.isTeachable || plan.missing.length > 0} onclick={() => void save(false)}>
      Only remember the format
    </Button>
    <Button variant="primary" size="m" disabled={!alert.isTeachable || plan.missing.length > 0} loading={saving} onclick={() => void save(true)}>
      Approve and remember
    </Button>
  {/snippet}
</SidePanel>

<style>
  .teach {
    display: grid;
    gap: var(--space-16);
  }

  .teach p {
    margin: 0;
  }

  .tokens {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }

  .token {
    display: inline-flex;
    gap: var(--space-6);
    align-items: center;
    min-height: var(--size-touch-min);
    padding: var(--space-4) var(--space-12);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-full);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    cursor: pointer;
  }

  .token.is-marked {
    border-color: var(--c-accent-default);
    background: var(--c-accent-subtle);
  }

  .token:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }

  .tag {
    padding: 0 var(--space-6);
    border-radius: var(--radius-xs);
    background: var(--v3-surface-3);
  }

  .secondary {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }
</style>
