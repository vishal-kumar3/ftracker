<script lang="ts">
  import { DEFAULT_DASHBOARD_FILTERS, uniqueMerchantNames, type DashboardFilters } from "../../analytics/dashboardFilters";
  import type { SyncTransaction } from "../../api/types";
  import { dashboardFilters } from "../../store/dashboardFilters.svelte";
  import Button from "../ds/Button.svelte";
  import Dialog from "../ds/Dialog.svelte";
  import Field from "../ds/Field.svelte";
  import Select from "../ds/Select.svelte";
  import Switch from "../ds/Switch.svelte";

  type Props = {
    rows: readonly SyncTransaction[];
    onclose: () => void;
  };

  let { rows, onclose }: Props = $props();

  const start: DashboardFilters = dashboardFilters.filters;
  let dateFrom: string = $state(start.dateFrom);
  let dateTo: string = $state(start.dateTo);
  let merchant: string = $state(start.merchantNames[0] ?? "");
  let noCategory: boolean = $state(start.uncategorizedOnly);
  let rangeError: string | null = $state(null);

  const merchantOptions = $derived([
    { value: "", label: "All merchants" },
    ...uniqueMerchantNames(rows).map((name) => ({ value: name, label: name })),
  ]);

  function apply(): void {
    if (dateFrom !== "" && dateTo !== "" && dateFrom > dateTo) {
      rangeError = "The start date is after the end date.";
      return;
    }
    dashboardFilters.patch({
      dateFrom,
      dateTo,
      merchantNames: merchant === "" ? [] : [merchant],
      uncategorizedOnly: noCategory,
    });
    onclose();
  }

  function clearAll(): void {
    dashboardFilters.setFilters({ ...DEFAULT_DASHBOARD_FILTERS });
    onclose();
  }
</script>

<Dialog open title="All filters" onclose={onclose}>
  <div class="grid">
    <Field id="filter-from" label="From" type="date" bind:value={dateFrom} error={rangeError ?? undefined} />
    <Field id="filter-to" label="To" type="date" bind:value={dateTo} />
  </div>
  <Select id="filter-merchant" label="Merchant" value={merchant} options={merchantOptions} onchange={(v) => (merchant = v)} />
  <Switch checked={noCategory} label="Only spends with no category" onchange={(v) => (noCategory = v)} />
  {#snippet actions()}
    <Button variant="secondary" size="m" onclick={clearAll}>Clear all</Button>
    <Button variant="primary" size="m" onclick={apply}>Show spends</Button>
  {/snippet}
</Dialog>

<style>
  .grid {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    gap: var(--space-12);
  }
</style>
