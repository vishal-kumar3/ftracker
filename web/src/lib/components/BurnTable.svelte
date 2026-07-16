<script lang="ts">
  import type { CategoryBurn } from "../analytics/aggregates";
  import { labelCategory } from "../categories";
  import { formatInrMajor } from "../format/money";

  type Props = {
    burns: CategoryBurn[];
  };

  let { burns }: Props = $props();

  const visible = $derived(
    burns.filter(
      (row: CategoryBurn): boolean =>
        row.budgetMinor !== null || row.spentMinor > 0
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
  <section class="panel burn">
    <h2 class="section-title">Category burn</h2>
    <table>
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
            <td>{labelCategory(row.categoryId)}</td>
            <td class="tabular">{formatInrMajor(row.spentMinor)}</td>
            <td class="tabular">
              {row.budgetMinor === null ? "—" : formatInrMajor(row.budgetMinor)}
            </td>
            <td class="tabular">
              {row.remainingMinor === null ? "—" : formatInrMajor(row.remainingMinor)}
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
  </section>
{/if}

<style>
  .burn {
    overflow-x: auto;
  }

  table {
    width: 100%;
    border-collapse: collapse;
    font-size: 0.95rem;
  }

  th,
  td {
    padding: calc(var(--space) * 1.25) 0;
    border-bottom: 1px solid var(--border);
    text-align: left;
  }

  th:not(:first-child),
  td.tabular {
    text-align: right;
  }

  th:last-child,
  td:last-child {
    text-align: right;
  }

  .over {
    color: var(--danger);
  }

  .at-risk {
    color: var(--warning);
  }
</style>
