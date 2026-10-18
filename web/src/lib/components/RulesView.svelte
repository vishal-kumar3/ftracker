<script lang="ts">
  import { fetchRules, putRules, SyncApiError } from "../api/syncClient";
  import { catalogOptions, labelCategory } from "../categories";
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
  const categoryOptions = $derived(catalogOptions(ledger.categories));
  let categoryId = $state(catalogOptions([])[0]?.id ?? "dining");
  let page = $state(1);
  let status = $state<string | null>(null);
  let isBusy = $state(false);

  const paged = $derived(paginate(rules, page, PAGE_SIZE));
  const description = $derived(
    ledger.session !== null
      ? "Phone is source of truth when Sync Mode is connected. Matching still runs in this browser on connect and refresh."
      : "Connect Sync Mode to store rules on the phone. Until then, this browser only."
  );

  $effect(() => {
    const session = ledger.session;
    if (session === null) {
      return;
    }
    let cancelled = false;
    void (async (): Promise<void> => {
      isBusy = true;
      status = null;
      try {
        const remote = await fetchRules(session);
        if (cancelled) {
          return;
        }
        const phoneRules: MerchantRule[] = remote.items.map((row) => ({
          id: row.id,
          merchantContains: row.merchantContains,
          categoryId: row.categoryId,
        }));
        if (phoneRules.length === 0) {
          const local: MerchantRule[] = loadRules();
          if (local.length > 0) {
            await putRules(session, { rules: local });
            if (cancelled) {
              return;
            }
            rules = local;
            saveRules(local);
            status = "Migrated browser rules to phone.";
            void ledger.applyMatchingRules();
            return;
          }
        }
        rules = phoneRules;
        saveRules(phoneRules);
        void ledger.applyMatchingRules();
      } catch (error) {
        if (!cancelled) {
          status =
            error instanceof SyncApiError
              ? error.message
              : "Could not load rules from phone.";
        }
      } finally {
        if (!cancelled) {
          isBusy = false;
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  });

  async function persist(next: MerchantRule[]): Promise<void> {
    rules = next;
    saveRules(next);
    page = 1;
    const session = ledger.session;
    if (session === null) {
      return;
    }
    isBusy = true;
    status = null;
    try {
      await putRules(session, { rules: next });
    } catch (error) {
      status =
        error instanceof SyncApiError
          ? error.message
          : "Could not save rules to phone.";
    } finally {
      isBusy = false;
    }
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
    void persist([rule, ...rules]);
    merchantContains = "";
    void ledger.applyMatchingRules();
  }

  function removeRule(id: string): void {
    void persist(rules.filter((rule) => rule.id !== id));
  }
</script>

<section>
  <PageHeader title="Rules" {description} />

  {#if status !== null}
    <p class="status" role="status">{status}</p>
  {/if}

  <form class="add panel responsive-grid responsive-grid--form" onsubmit={addRule}>
    <label class="field">
      Merchant contains
      <input
        type="text"
        bind:value={merchantContains}
        placeholder="dominos"
        required
        disabled={isBusy}
      />
    </label>
    <label class="field">
      Category
      <select bind:value={categoryId} disabled={isBusy}>
        {#each categoryOptions as category}
          <option value={category.id}>{category.label}</option>
        {/each}
      </select>
    </label>
    <button type="submit" class="btn btn-primary" disabled={isBusy}>Add rule</button>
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
            {labelCategory(rule.categoryId, categoryOptions)}
          </span>
          <button
            type="button"
            class="btn btn-danger"
            disabled={isBusy}
            onclick={() => removeRule(rule.id)}>Remove</button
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
  .status {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--c-text-secondary);
  }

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
    border-bottom: 1px solid var(--c-border-subtle);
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
