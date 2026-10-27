<script lang="ts">
  import type { CategoryBurn } from "../analytics/aggregates";
  import { labelCategory } from "../categories";
  import { ledger } from "../store/ledger.svelte";
  import { formatInrMajor } from "../format/money";

  type Props = {
    burns: CategoryBurn[];
  };

  let { burns }: Props = $props();

  const visible = $derived(
    burns.filter(
      (row: CategoryBurn): boolean => row.budgetMinor !== null || row.spentMinor > 0
    )
  );

  function statusLabel(status: CategoryBurn["status"]): string {
    if (status === "over") {
      return "Over";
    }
    if (status === "at_risk") {
      return "At risk";
    }
    if (status === "on_track") {
      return "On track";
    }
    return "—";
  }
</script>

{#if visible.length > 0}
  <section class="panel">
    <h2 class="section-title">Category burn</h2>
    <div class="table-scroll">
      <table class="data-table">
        <caption class="sr-only">Category spend versus budget</caption>
        <thead>
          <tr>
            <th scope="col">Category</th>
            <th scope="col">Spent</th>
            <th scope="col">Budget</th>
            <th scope="col">Remaining</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {#each visible as row (row.categoryId)}
            <tr>
              <td>{labelCategory(row.categoryId, ledger.categories)}</td>
              <td class="tabular">{formatInrMajor(row.spentMinor)}</td>
              <td class="tabular">
                {row.budgetMinor === null ? "—" : formatInrMajor(row.budgetMinor)}
              </td>
              <td class="tabular">
                {#if row.remainingMinor === null}
                  —
                {:else if row.remainingMinor < 0}
                  {formatInrMajor(-row.remainingMinor)} over
                {:else}
                  {formatInrMajor(row.remainingMinor)}
                {/if}
              </td>
              <td
                class:over={row.status === "over"}
                class:at-risk={row.status === "at_risk"}
              >
                {statusLabel(row.status)}
              </td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  </section>
{/if}

<style>
  .over {
    color: var(--c-status-overdue);
  }

  .at-risk {
    color: var(--c-status-warning);
  }
</style>
