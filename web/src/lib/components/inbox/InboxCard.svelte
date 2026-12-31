<script lang="ts">
  import { fetchApprovalPreview, type ApprovalPreview, type InboxItem } from "../../api/parity/inbox";
  import { catalogOptions } from "../../categories";
  import { formatInrWhole, formatOccurredAt } from "../../format/money";
  import { inbox } from "../../inbox/inbox.svelte";
  import { categoryChoices, isReady, merchantHistory, plural } from "../../inbox/inboxLogic";
  import { ledger } from "../../store/ledger.svelte";
  import AmountText from "../ds/AmountText.svelte";
  import Button from "../ds/Button.svelte";
  import Chip from "../ds/Chip.svelte";
  import Dialog from "../ds/Dialog.svelte";
  import Field from "../ds/Field.svelte";
  import { saveCategories } from "../../organise/actions";
  import { categoryIdFromLabel, emojiError, labelError } from "../../organise/categoryEdits";
  import ProgressBar, { type ProgressTone } from "../ds/ProgressBar.svelte";
  import { budgetProgress, type BudgetState } from "../ds/logic";
  import { shortcutBlocked } from "../spends/keyboard";

  type Props = { item: InboxItem };

  let { item }: Props = $props();

  let pickedFor: string | null = $state(null);
  let pickedId: string | null = $state(null);
  let showAll: boolean = $state(false);
  let newLabel: string | null = $state(null);
  let newEmoji: string = $state("");
  let newError: string | null = $state(null);
  let preview = $state<ApprovalPreview | null>(null);

  const options = $derived(catalogOptions(ledger.categories));
  const labelFor = (id: string | null): string | null => options.find((option) => option.id === id)?.label ?? null;
  const choices: string[] = $derived(
    categoryChoices(
      inbox.rankedCategoryIds,
      options.map((option) => option.id),
      item.suggestedCategoryId ?? item.categoryId,
    ),
  );
  const chosen: string | null = $derived(
    pickedFor === item.transactionId ? pickedId : (item.categoryId ?? item.suggestedCategoryId),
  );
  const chosenLabel: string | null = $derived(labelFor(chosen));
  const visibleChoices: string[] = $derived(showAll ? choices : choices.slice(0, 3));
  const approveLabel: string = $derived(chosenLabel === null ? "Approve" : `Approve as ${chosenLabel}`);
  const upiPayee: string | null = $derived(item.payeeVpa ?? item.payerVpa);
  const history: number = $derived(merchantHistory(ledger.activeRows, item.merchantName, chosen));
  const next: InboxItem[] = $derived(inbox.visible.slice(inbox.index + 1, inbox.index + 4));
  const moneyWord: string = $derived(
    item.type === "CREDIT" ? "Money in" : item.type === "TRANSFER" ? "Own transfer" : "Money out",
  );
  const tone = $derived(item.type === "CREDIT" ? "credit" : "debit");
  const month: string = $derived(
    preview === null
      ? ""
      : new Date(Number(preview.month.slice(0, 4)), Number(preview.month.slice(5, 7)) - 1, 1).toLocaleString("en-IN", {
          month: "long",
        }),
  );
  const budget = $derived(
    preview?.budgetMinor == null ? null : budgetProgress(preview.categorySpentAfterMinor, preview.budgetMinor),
  );
  const toneFor = (state: BudgetState): ProgressTone => (state === "over" ? "over" : state === "near" ? "attention" : "neutral");

  $effect(() => {
    const session = ledger.session;
    const id: string = item.transactionId;
    const categoryId: string | null = chosen;
    preview = null;
    if (session === null) return;
    let stale: boolean = false;
    fetchApprovalPreview(session, id, categoryId)
      .then((next) => {
        if (!stale) preview = next;
      })
      .catch(() => {
        if (!stale) preview = null;
      });
    return () => {
      stale = true;
    };
  });

  function pick(id: string | null): void {
    pickedFor = item.transactionId;
    pickedId = id;
  }

  function approve(): void {
    void inbox.approve(item, chosen, chosenLabel ?? "no category");
  }

  async function addCategory(): Promise<void> {
    const label: string = newLabel ?? "";
    newError = labelError(label) ?? emojiError(newEmoji);
    if (newError !== null) return;
    const id: string = categoryIdFromLabel(label, new Set(ledger.categories.map((row) => row.id)));
    try {
      await saveCategories(ledger.categories, { kind: "add", label, emoji: newEmoji.trim() || null });
      newLabel = null;
      newEmoji = "";
      showAll = true;
      pick(id);
    } catch (err: unknown) {
      newError = err instanceof Error ? err.message : "Could not add the category.";
    }
  }

  function onKey(event: KeyboardEvent): void {
    if (inbox.prompt !== null || shortcutBlocked(event)) return;
    const key: string = event.key.toLowerCase();
    const digit: number = Number(key);
    if (Number.isInteger(digit) && digit >= 1 && digit <= 3) {
      const id: string | undefined = visibleChoices[digit - 1];
      if (id !== undefined) {
        event.preventDefault();
        pick(id);
      }
      return;
    }
    switch (key) {
      case "a":
        event.preventDefault();
        approve();
        break;
      case "d":
        event.preventDefault();
        void inbox.discard([item]);
        break;
      case "e":
        event.preventDefault();
        inbox.open({ kind: "edit", item });
        break;
      case "b":
        event.preventDefault();
        inbox.open({ kind: "bank", item });
        break;
      case "m":
        event.preventDefault();
        showAll = !showAll;
        break;
      case "j":
        event.preventDefault();
        inbox.move(1);
        break;
      case "k":
        event.preventDefault();
        inbox.move(-1);
        break;
      case "z":
        if (ledger.toast?.onAction) {
          event.preventDefault();
          const undo = ledger.toast.onAction;
          ledger.dismissToast();
          undo();
        }
        break;
    }
  }
</script>

<svelte:window onkeydown={onKey} />

<div class="card-review">
  <div class="main">
    <article class="slip" class:is-duplicate={item.isPossibleDuplicate} aria-labelledby="inbox-current-title">
      <header class="slip-head">
        <span class="text-label-m">
          {item.accountDisplayName ?? "No card matched"}{item.channel ? ` · ${item.channel}` : ""}
        </span>
        <span class="confidence text-label-s" class:is-ready={isReady(item)}>
          {isReady(item) ? "High confidence" : item.confidenceBand === "LOW" ? "Low confidence" : "Medium confidence"}
        </span>
      </header>

      <h2 id="inbox-current-title" class="merchant text-title-m">{item.merchantName ?? "Payee not read"}</h2>
      <p class="amount">
        {#if item.amountMinor !== null}
          <AmountText amountMinor={item.amountMinor} {tone} size="hero" />
        {:else}
          <span class="text-title-m">Amount not read</span>
        {/if}
      </p>
      <p class="when text-body-m">
        {moneyWord} · {formatOccurredAt(item.occurredAtEpochMs)}{item.isTimeUnknown ? " (time unknown)" : ""}
      </p>

      {#if item.isPossibleDuplicate}
        <p class="why text-body-m">
          This may be a spend you already have. Is it the same spend or a second one?
        </p>
        <div class="twin">
          <p class="text-label-m">{item.isDuplicateOfReviewed ? "Already in your spends" : "Also waiting in your Inbox"}</p>
          <p class="text-body-m">
            {item.duplicateOfMerchant ?? "Payee not read"} · {item.duplicateOfAmountMinor === null ? "amount not read" : formatInrWhole(item.duplicateOfAmountMinor)}{item.duplicateOfOccurredAtEpochMs === null ? "" : ` · ${formatOccurredAt(item.duplicateOfOccurredAtEpochMs)}`}
          </p>
        </div>
      {:else}
        <p class="why text-body-m">
          {isReady(item)
            ? "The alert had everything we needed."
            : item.needsNameConfirmation
              ? "Is the payee name right? Edit it if not, then approve."
              : "Check this one before you approve. The payee or amount may be off."}
        </p>
      {/if}

      <Button variant="secondary" size="m" onclick={() => inbox.open({ kind: "bank", item })}>
        See the bank's message
      </Button>
    </article>

    {#if item.isPossibleDuplicate}
      <div class="actions dup-actions">
        <Button variant="primary" size="l" onclick={() => void inbox.notDuplicate(item)}>Two spends</Button>
        <Button variant="secondary" size="l" onclick={() => void inbox.discard([item])}>Same spend</Button>
      </div>
    {:else}
      <div class="chips" role="group" aria-label="Category">
        {#each visibleChoices as id, position (id)}
          <span class="chip-slot" class:extra={position === 2 && !showAll}>
            <Chip selected={chosen === id} onclick={() => pick(id)}>{labelFor(id)}</Chip>
          </span>
        {/each}
        <Chip selected={showAll} onclick={() => (showAll = !showAll)}>More</Chip>
        <Chip selected={false} onclick={() => (newLabel = "")}>New category</Chip>
      </div>

      {#if newLabel !== null}
        <Dialog open title="New category" onclose={() => (newLabel = null)}>
          <Field label="Name" bind:value={newLabel} error={newError ?? undefined} />
          <Field label="Emoji (optional)" bind:value={newEmoji} />
          {#snippet actions()}
            <Button variant="secondary" size="m" onclick={() => (newLabel = null)}>Cancel</Button>
            <Button variant="primary" size="m" onclick={() => void addCategory()}>Add and pick</Button>
          {/snippet}
        </Dialog>
      {/if}

      <div class="actions">
        <Button variant="secondary" size="l" onclick={() => void inbox.discard([item])}>Discard</Button>
        <Button variant="secondary" size="l" onclick={() => inbox.open({ kind: "edit", item })}>Edit</Button>
        <Button variant="primary" size="l" onclick={approve}>{approveLabel}</Button>
      </div>
    {/if}
  </div>

  <aside class="aside" aria-label="Before you approve">
    <section class="block">
      <h3 class="text-title-s">Before you approve</h3>
      {#if preview}
        <p class="text-body-m">
          {month} would be {formatInrWhole(preview.monthSpendAfterMinor)}{preview.monthSpendDeltaMinor > 0 ? ` (+${formatInrWhole(preview.monthSpendDeltaMinor)} from this)` : ""}.
        </p>
        {#if budget && preview.budgetMinor !== null}
          <p class="text-body-s">
            {labelFor(chosen) ?? "Category"} · {formatInrWhole(preview.categorySpentAfterMinor)} of {formatInrWhole(preview.budgetMinor)}
          </p>
          <ProgressBar
            percent={budget.percent}
            tone={toneFor(budget.state)}
            label={budget.state === "over"
              ? `${formatInrWhole(budget.overMinor)} over budget`
              : `${formatInrWhole(budget.remainingMinor)} left after this`}
          />
        {:else}
          <p class="text-body-s">No budget for this category.</p>
        {/if}
        {#if history > 0 && item.merchantName}
          <p class="text-body-s">
            You filed {item.merchantName} here {plural(history, "time")} before.
          </p>
        {/if}
      {:else}
        <p class="text-body-s">Working out the month…</p>
      {/if}
    </section>

    {#if upiPayee !== null && item.counterpartyId === null}
      <section class="block">
        <p class="text-body-m">Who is {upiPayee}?</p>
        <Button variant="secondary" size="m" onclick={() => inbox.open({ kind: "payee", item })}>
          Name this UPI ID
        </Button>
      </section>
    {/if}

    <section class="block">
      <h3 class="text-title-s">Next up</h3>
      {#if next.length === 0}
        <p class="text-body-s">Nothing else waiting.</p>
      {:else}
        <ul class="next">
          {#each next as row (row.transactionId)}
            <li>
              <button type="button" class="next-row" onclick={() => inbox.goTo(inbox.visible.indexOf(row))}>
                <span class="text-body-m">{row.merchantName ?? "Payee not read"}</span>
                <span class="text-body-s">{row.accountDisplayName ?? "No card matched"} · {formatOccurredAt(row.occurredAtEpochMs)}</span>
              </button>
            </li>
          {/each}
        </ul>
      {/if}
    </section>

    {#if inbox.unreadableCount > 0}
      <section class="block">
        <p class="text-body-m">
          {plural(inbox.unreadableCount, "alert")} we could not read
        </p>
        <p class="text-body-s">Its format is not supported yet. Teach it once, or set it aside.</p>
        <Button variant="secondary" size="m" onclick={() => inbox.setFilter("teach")}>Open unreadable alerts</Button>
      </section>
    {/if}

    <p class="note text-body-s">Bank alerts are read on your phone. Change notification access there.</p>
  </aside>
</div>

<style>
  .card-review {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(16rem, 22rem);
    gap: var(--space-24);
    align-items: start;
    color: var(--v3-text-1);
  }

  .main {
    display: grid;
    gap: var(--space-16);
    min-width: 0;
  }

  .slip {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-24);
    border-radius: var(--comp-radius-card);
    background: var(--v3-card-paper);
    color: var(--v3-on-card-ink);
  }

  .slip.is-duplicate {
    background: var(--v3-state-attention-bg);
  }

  .slip-head {
    display: flex;
    justify-content: space-between;
    gap: var(--space-12);
    align-items: center;
    color: var(--v3-on-card-ink-2);
  }

  .confidence {
    padding: var(--space-2) var(--space-8);
    border-radius: var(--radius-full);
    background: var(--v3-state-attention-bg);
    color: var(--v3-on-card-attention);
  }

  .confidence.is-ready {
    background: var(--v3-state-positive-bg);
    color: var(--v3-state-positive);
  }

  .merchant,
  .when,
  .why {
    margin: 0;
  }

  .amount {
    margin: var(--space-8) 0;
  }

  .why {
    color: var(--v3-on-card-ink-2);
  }

  .twin {
    padding: var(--space-12);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-md);
  }

  .twin p {
    margin: 0;
  }

  .chips {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }

  .actions {
    display: grid;
    grid-template-columns: 1fr 1fr 1.6fr;
    gap: var(--space-8);
  }

  .dup-actions {
    grid-template-columns: 1fr 1fr;
  }

  .aside {
    display: grid;
    gap: var(--space-16);
  }

  .block {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-16) var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--comp-radius-card);
    background: var(--v3-surface-1);
  }

  .block h3,
  .block p {
    margin: 0;
  }

  .next {
    display: grid;
    gap: var(--space-4);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .next-row {
    display: grid;
    width: 100%;
    min-height: var(--size-touch-min);
    padding: var(--space-8) 0;
    border: 0;
    background: transparent;
    color: inherit;
    text-align: left;
    cursor: pointer;
  }

  .next-row:focus-visible {
    outline: var(--comp-stroke-focus) solid var(--c-focus-ring);
    outline-offset: var(--space-2);
  }

  .note {
    margin: 0;
    color: var(--v3-text-2);
  }

  @media (max-width: 899px) {
    .card-review {
      grid-template-columns: minmax(0, 1fr);
    }
  }

  @media (max-width: 480px) {
    .chip-slot.extra {
      display: none;
    }

    .actions,
    .dup-actions {
      grid-template-columns: 1fr 1fr;
    }

    .dup-actions {
      grid-template-columns: 1fr;
    }

    .actions :global(button:last-child) {
      grid-column: 1 / -1;
    }
  }
</style>
