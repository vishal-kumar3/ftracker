<script lang="ts">
  import { ledger } from "../store/ledger.svelte";
  import { labelCategory } from "../categories";
  import { formatDateOnly } from "../format/money";

  const active = $derived(
    ledger.counterparties
      .filter((row) => row.deletedAtEpochMs === null)
      .sort((a, b) => a.displayName.localeCompare(b.displayName))
  );
</script>

<section class="page" aria-labelledby="counterparties-title">
  <h1 id="counterparties-title">Counterparties</h1>
  {#if active.length === 0}
    <p class="sub">No counterparties have been learned on the phone yet.</p>
  {:else}
    <div class="list">
      {#each active as counterparty (counterparty.id)}
        <article class="panel">
          <h2>{counterparty.displayName}</h2>
          <p class="sub">{counterparty.kind}{counterparty.defaultCategoryId ? ` · ${labelCategory(counterparty.defaultCategoryId, ledger.categories)}` : ""}</p>
          {#if counterparty.identifiers.length === 0}
            <p class="sub">No identifiers stored.</p>
          {:else}
            <ul>
              {#each counterparty.identifiers as identifier (identifier.id)}
                <li>
                  <span>{identifier.idType}</span>
                  <strong>{identifier.normalizedValue}</strong>
                  <span class="sub">{identifier.source} · {formatDateOnly(identifier.lastSeenAtEpochMs)}</span>
                </li>
              {/each}
            </ul>
          {/if}
        </article>
      {/each}
    </div>
  {/if}
</section>

<style>
  .page { display: grid; gap: var(--space); }
  .sub { color: var(--c-text-secondary); }
  .list { display: grid; gap: var(--space); }
  .panel h2 { margin: 0; }
  ul { list-style: none; margin: var(--space) 0 0; padding: 0; display: grid; gap: var(--space); }
  li { display: grid; grid-template-columns: 9rem 1fr; gap: calc(var(--space) * 0.25) var(--space); }
  li strong { overflow-wrap: anywhere; }
</style>
