<script lang="ts">
  import { currentMonthBounds, sumSpendByCategory } from "../analytics/aggregates";
  import type { SyncLedgerCategory } from "../api/types";
  import { formatInrWhole } from "../format/money";
  import { actionMessage, saveCategories } from "../organise/actions";
  import { emojiError, labelError } from "../organise/categoryEdits";
  import { ledger } from "../store/ledger.svelte";
  import Button from "./ds/Button.svelte";
  import Dialog from "./ds/Dialog.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import Field from "./ds/Field.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
  import SidePanel from "./ds/SidePanel.svelte";

  const EMOJI_SUGGESTIONS: readonly string[] = [
    "🏋️", "🍽️", "🛒", "🎓", "✈️", "💊", "🐶", "🎮", "🎁", "👕", "💡", "☕", "🚗", "🏠", "🎵", "📚",
  ];

  type Editing = { mode: "new" } | { mode: "edit"; category: SyncLedgerCategory };

  let editing: Editing | null = $state(null);
  let label: string = $state("");
  let emoji: string = $state("");
  let labelMessage: string | null = $state(null);
  let emojiMessage: string | null = $state(null);
  let formError: string | null = $state(null);
  let saving: boolean = $state(false);
  let toDelete: SyncLedgerCategory | null = $state(null);

  const session = $derived(ledger.session);
  const sorted = $derived([...ledger.categories].sort((a, b) => a.position - b.position));
  const builtIns = $derived(sorted.filter((row) => row.isBuiltIn));
  const customs = $derived(sorted.filter((row) => !row.isBuiltIn));
  const monthBounds = currentMonthBounds();
  const spentById = $derived(
    new Map(
      sumSpendByCategory(ledger.activeRows, monthBounds.startMs, monthBounds.endMs).map((row) => [
        row.categoryId,
        row.amountMinor,
      ]),
    ),
  );
  const editingBuiltIn: boolean = $derived(isEditingBuiltIn());

  function isEditingBuiltIn(): boolean {
    return editing?.mode === "edit" && editing.category.isBuiltIn;
  }

  function openNew(): void {
    editing = { mode: "new" };
    label = "";
    emoji = "";
    labelMessage = null;
    emojiMessage = null;
    formError = null;
  }

  function openEdit(category: SyncLedgerCategory): void {
    editing = { mode: "edit", category };
    label = category.label;
    emoji = category.emoji ?? "";
    labelMessage = null;
    emojiMessage = null;
    formError = null;
  }

  async function save(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (editing === null || session === null || saving) return;
    labelMessage = labelError(label);
    emojiMessage = editingBuiltIn ? null : emojiError(emoji);
    if (labelMessage !== null || emojiMessage !== null) return;
    const nextEmoji: string | null = emoji.trim() === "" ? null : emoji.trim();
    saving = true;
    formError = null;
    try {
      await saveCategories(
        ledger.categories,
        editing.mode === "new"
          ? { kind: "add", label: label.trim(), emoji: nextEmoji }
          : { kind: "update", id: editing.category.id, label: label.trim(), emoji: nextEmoji },
      );
      editing = null;
    } catch (error) {
      formError = actionMessage(error);
    } finally {
      saving = false;
    }
  }

  async function deleteCategory(): Promise<void> {
    if (toDelete === null || saving) return;
    saving = true;
    try {
      await saveCategories(ledger.categories, { kind: "delete", id: toDelete.id });
      ledger.showToast({ message: `${toDelete.label} deleted` });
      toDelete = null;
      editing = null;
    } catch (error) {
      ledger.showToast({ message: actionMessage(error) });
    } finally {
      saving = false;
    }
  }
</script>

<PageHeader
  title="Categories"
  sub={session === null
    ? "Connect Sync Mode to change categories. Shown from your last sync."
    : `${builtIns.length} built in and ${customs.length} of yours. Tap a category to rename it. Yours can also get an emoji or be deleted.`}
>
  {#snippet actions()}
    <Button
      variant="primary"
      size="m"
      icon="plus"
      disabled={session === null || ledger.categories.length === 0}
      onclick={openNew}
    >
      New category
    </Button>
  {/snippet}
</PageHeader>

{#if ledger.categories.length === 0}
  <div class="panel">
    <EmptyState title="No categories yet" body="Categories appear here after the phone shares its list." />
  </div>
{:else}
  <section class="group" aria-labelledby="built-in-title">
    <h2 id="built-in-title" class="label">Built in</h2>
    <ul class="panel">
      {#each builtIns as category (category.id)}
        <li>
          <button type="button" class="row" disabled={session === null} onclick={() => openEdit(category)}>
            <span class="name">{category.label}</span>
            <span class="spend tabular">{formatInrWhole(spentById.get(category.id) ?? 0)} this month</span>
          </button>
        </li>
      {/each}
    </ul>
  </section>

  <section class="group" aria-labelledby="custom-title">
    <h2 id="custom-title" class="label">Yours</h2>
    {#if customs.length === 0}
      <p class="hint">No categories of your own yet. Add one for something the built-in list does not cover.</p>
    {:else}
      <ul class="panel">
        {#each customs as category (category.id)}
          <li>
            <button type="button" class="row" disabled={session === null} onclick={() => openEdit(category)}>
              <span class="name">{category.emoji ? `${category.emoji} ` : ""}{category.label}</span>
              <span class="spend tabular">{formatInrWhole(spentById.get(category.id) ?? 0)} this month</span>
            </button>
          </li>
        {/each}
      </ul>
    {/if}
  </section>
{/if}

<SidePanel
  open={editing !== null}
  title={editing?.mode === "new" ? "New category" : editingBuiltIn ? "Rename category" : "Edit category"}
  onclose={() => (editing = null)}
>
  <form id="category-form" class="form" onsubmit={save} novalidate>
    <Field
      id="category-label"
      label="Name"
      placeholder="Gym"
      bind:value={label}
      error={labelMessage ?? undefined}
      disabled={saving}
    />
    {#if !editingBuiltIn}
      <Field
        id="category-emoji"
        label="Emoji (optional)"
        placeholder="🏋️"
        helper="One emoji. Leave empty for none."
        bind:value={emoji}
        error={emojiMessage ?? undefined}
        disabled={saving}
      />
      <div class="emoji-grid" role="group" aria-label="Suggested emoji">
        {#each EMOJI_SUGGESTIONS as suggestion (suggestion)}
          <button
            type="button"
            class="emoji"
            aria-label={`Use ${suggestion}`}
            aria-pressed={emoji === suggestion}
            onclick={() => (emoji = suggestion)}
          >
            {suggestion}
          </button>
        {/each}
      </div>
    {/if}
    {#if formError}<p class="error" role="alert">{formError}</p>{/if}
  </form>
  {#snippet footer()}
    {#if editing?.mode === "edit" && !editing.category.isBuiltIn}
      <Button variant="danger" size="m" disabled={saving} onclick={() => (toDelete = editing?.mode === "edit" ? editing.category : null)}>
        Delete
      </Button>
    {/if}
    <Button variant="secondary" size="m" onclick={() => (editing = null)}>Cancel</Button>
    <Button variant="primary" size="m" type="submit" loading={saving} form="category-form">Save changes</Button>
  {/snippet}
</SidePanel>

<Dialog open={toDelete !== null} title={`Delete ${toDelete?.label ?? "category"}?`} onclose={() => (toDelete = null)}>
  <p class="hint">Spends keep their old label. It only leaves the list.</p>
  {#snippet actions()}
    <Button variant="secondary" size="m" onclick={() => (toDelete = null)}>Cancel</Button>
    <Button variant="danger" size="m" loading={saving} onclick={() => void deleteCategory()}>Delete category</Button>
  {/snippet}
</Dialog>

<style>
  .group {
    margin-top: var(--space-24);
  }

  .label {
    margin: 0 0 var(--space-8);
    color: var(--v3-text-2);
    font: var(--v3-type-label-m);
  }

  .hint,
  .error {
    margin: 0;
    font: var(--v3-type-body-s);
  }

  .hint {
    color: var(--v3-text-2);
  }

  .error {
    color: var(--v3-state-over);
  }

  .panel {
    margin: 0;
    padding: 0 var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
    list-style: none;
  }

  li {
    border-bottom: 1px solid var(--v3-line-soft);
  }

  li:last-child {
    border-bottom: 0;
  }

  .row {
    display: flex;
    width: 100%;
    min-height: var(--space-48);
    align-items: center;
    justify-content: space-between;
    gap: var(--space-16);
    padding: 0;
    border: 0;
    background: none;
    color: inherit;
    font: var(--v3-type-body-l);
    text-align: left;
    cursor: pointer;
  }

  .row:disabled {
    cursor: default;
  }

  .spend {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .form {
    display: grid;
    gap: var(--space-16);
  }

  .emoji-grid {
    display: grid;
    grid-template-columns: repeat(8, minmax(0, 1fr));
    gap: var(--space-8);
  }

  .emoji {
    min-height: var(--space-48);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-m);
    background: var(--v3-surface-1);
    font-size: 1.25rem;
    cursor: pointer;
  }

  .emoji[aria-pressed="true"] {
    border-color: var(--v3-text-1);
  }
</style>
