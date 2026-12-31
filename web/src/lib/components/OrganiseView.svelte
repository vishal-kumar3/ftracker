<script lang="ts">
  import { navigate, type OrganiseTab } from "../router";
  import BudgetsView from "./BudgetsView.svelte";
  import CategoriesView from "./CategoriesView.svelte";
  import CounterpartiesView from "./CounterpartiesView.svelte";
  import RulesView from "./RulesView.svelte";
  import Segmented from "./ds/Segmented.svelte";

  type Props = {
    tab: OrganiseTab;
  };

  let { tab }: Props = $props();

  const options: readonly { value: OrganiseTab; label: string }[] = [
    { value: "budgets", label: "Budgets" },
    { value: "rules", label: "Rules" },
    { value: "categories", label: "Categories" },
    { value: "merchants", label: "Merchants" },
  ];
</script>

<div class="organise">
  <Segmented
    label="Organise sections"
    {options}
    value={tab}
    onchange={(next: OrganiseTab) => navigate({ name: "organise", tab: next })}
  />

  {#if tab === "budgets"}
    <BudgetsView />
  {:else if tab === "rules"}
    <RulesView />
  {:else if tab === "categories"}
    <CategoriesView />
  {:else}
    <CounterpartiesView />
  {/if}
</div>

<style>
  .organise {
    display: grid;
    gap: var(--space-24);
  }
</style>
