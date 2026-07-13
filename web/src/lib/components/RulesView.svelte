<script lang="ts">
  import { CATEGORIES, labelCategory } from "../categories";
  import {
    loadRules,
    saveRules,
    type MerchantRule,
  } from "../rules/merchantRules";
  import { ledger } from "../store/ledger.svelte";

  let rules = $state<MerchantRule[]>(loadRules());
  let merchantContains = $state("");
  let categoryId = $state(CATEGORIES[0]);

  function persist(next: MerchantRule[]): void {
    rules = next;
    saveRules(next);
  }

  function addRule(event: Event): void {
    event.preventDefault();
    const needle = merchantContains.trim();
    if (needle === "") {
      return;
    }
    const rule: MerchantRule = {
      id: crypto.randomUUID(),
      merchantContains: needle,
      categoryId,
    };
    persist([rule, ...rules]);
    merchantContains = "";
    void ledger.applyMatchingRules();
  }

  function removeRule(id: string): void {
    persist(rules.filter((rule) => rule.id !== id));
  }
</script>

<section>
  <header>
    <h1>Merchant rules</h1>
    <p>
      Stored in this browser only. Matching uncategorized transactions are categorized on connect
      and refresh.
    </p>
  </header>

  <form class="add" onsubmit={addRule}>
    <label>
      Merchant contains
      <input type="text" bind:value={merchantContains} placeholder="dominos" required />
    </label>
    <label>
      Category
      <select bind:value={categoryId}>
        {#each CATEGORIES as category}
          <option value={category}>{labelCategory(category)}</option>
        {/each}
      </select>
    </label>
    <button type="submit">Add rule</button>
  </form>

  {#if rules.length === 0}
    <p class="empty">No rules yet.</p>
  {:else}
    <ul>
      {#each rules as rule (rule.id)}
        <li>
          <span>
            If merchant contains <strong>{rule.merchantContains}</strong> →
            {labelCategory(rule.categoryId)}
          </span>
          <button type="button" onclick={() => removeRule(rule.id)}>Remove</button>
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  header {
    margin-bottom: calc(var(--space) * 3);
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.4rem;
    font-weight: 600;
  }

  p {
    margin: 0;
    color: var(--brand-on-surface-variant);
    max-width: 40rem;
  }

  .add {
    display: flex;
    flex-wrap: wrap;
    gap: calc(var(--space) * 2);
    align-items: end;
    margin-bottom: calc(var(--space) * 3);
  }

  label {
    display: grid;
    gap: calc(var(--space) * 0.5);
    font-size: 0.85rem;
    color: var(--brand-on-surface-variant);
  }

  input,
  select {
    padding: calc(var(--space) * 0.75) var(--space);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
  }

  button {
    padding: calc(var(--space) * 1) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: transparent;
  }

  .add button {
    border: none;
    background: var(--brand-primary);
    color: var(--brand-on-primary);
  }

  ul {
    list-style: none;
    margin: 0;
    padding: 0;
  }

  li {
    display: flex;
    justify-content: space-between;
    gap: calc(var(--space) * 2);
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--border);
  }

  .empty {
    margin-top: calc(var(--space) * 2);
  }
</style>
