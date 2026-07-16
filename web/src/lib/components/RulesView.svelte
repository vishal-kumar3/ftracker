<script lang="ts">
  import { CATEGORIES, labelCategory } from "../categories";
  import {
    loadRules,
    saveRules,
    type MerchantRule,
  } from "../rules/merchantRules";
  import { ledger } from "../store/ledger.svelte";
  import { paginate } from "../ui/paginate";
  import EmptyState from "./EmptyState.svelte";
  import PageHeader from "./PageHeader.svelte";
  import PaginationBar from "./PaginationBar.svelte";

  const PAGE_SIZE = 20;

  let rules = $state<MerchantRule[]>(loadRules());
  let merchantContains = $state("");
  let categoryId = $state(CATEGORIES[0]);
  let page = $state(1);

  const paged = $derived(paginate(rules, page, PAGE_SIZE));

  function persist(next: MerchantRule[]): void {
    rules = next;
    saveRules(next);
    page = 1;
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
  <PageHeader
    title="Rules"
    description="Stored in this browser only. Matching uncategorized transactions are categorized on connect and refresh."
  />

  <form class="add panel responsive-grid responsive-grid--form" onsubmit={addRule}>
    <label class="field">
      Merchant contains
      <input type="text" bind:value={merchantContains} placeholder="dominos" required />
    </label>
    <label class="field">
      Category
      <select bind:value={categoryId}>
        {#each CATEGORIES as category}
          <option value={category}>{labelCategory(category)}</option>
        {/each}
      </select>
    </label>
    <button type="submit" class="btn btn-primary">Add rule</button>
  </form>

  {#if rules.length === 0}
    <EmptyState
      title="No merchant rules yet"
      body="Add a contains-match above. Matching uncategorized transactions update on connect and refresh."
    />
  {:else}
    <ul class="panel list">
      {#each paged.items as rule (rule.id)}
        <li>
          <span class="copy">
            If merchant contains <strong>{rule.merchantContains}</strong> →
            {labelCategory(rule.categoryId)}
          </span>
          <button type="button" class="btn btn-danger" onclick={() => removeRule(rule.id)}
            >Remove</button
          >
        </li>
      {/each}
      <li class="pager-row">
        <PaginationBar
          page={paged.page}
          pageCount={paged.pageCount}
          from={paged.from}
          to={paged.to}
          total={paged.total}
          label="Rules pagination"
          onPageChange={(next) => {
            page = next;
          }}
        />
      </li>
    </ul>
  {/if}
</section>

<style>
  .add {
    margin-bottom: calc(var(--space) * 3);
  }

  .add .btn-primary {
    justify-self: start;
  }

  .list {
    list-style: none;
    margin: 0;
    padding: calc(var(--space) * 0.5) calc(var(--space) * 2);
  }

  li {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: calc(var(--space) * 2);
    align-items: center;
    padding: calc(var(--space) * 1.5) 0;
    border-bottom: 1px solid var(--border);
  }

  li:last-child {
    border-bottom: none;
  }

  .copy {
    min-width: 0;
    flex: 1 1 12rem;
    overflow-wrap: anywhere;
  }

  .btn-danger {
    flex-shrink: 0;
  }

  .pager-row {
    display: block;
    padding: 0;
    border-bottom: none;
  }
</style>
