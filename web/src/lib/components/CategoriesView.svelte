<script lang="ts">
  import { ledger } from "../store/ledger.svelte";
  import EmptyState from "./ds/EmptyState.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
</script>

<PageHeader
  title="Categories"
  sub="Built-in and custom categories from your phone. Editing here comes later; change them on your phone for now."
/>

{#if ledger.categories.length === 0}
  <div class="panel">
    <EmptyState title="No categories yet" body="Categories appear here after the phone shares its list." />
  </div>
{:else}
  <ul class="panel list">
    {#each ledger.categories as category (category.id)}
      <li>
        <span class="name">{category.emoji ? `${category.emoji} ` : ""}{category.label}</span>
        <span class="kind">{category.isBuiltIn ? "Built in" : "Custom"}</span>
      </li>
    {/each}
  </ul>
{/if}

<style>
  .panel {
    margin-top: var(--space-24);
    padding: var(--space-8) var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  .list {
    margin-bottom: 0;
    padding: 0;
    list-style: none;
  }

  li {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-16);
    min-height: var(--space-48);
    border-bottom: 1px solid var(--v3-line-soft);
  }

  li:last-child {
    border-bottom: 0;
  }

  .name {
    font: var(--v3-type-body-l);
  }

  .kind {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }
</style>
