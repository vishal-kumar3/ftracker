<script lang="ts">
  import * as echarts from "echarts/core";
  import { PieChart } from "echarts/charts";
  import { TooltipComponent, LegendComponent } from "echarts/components";
  import { CanvasRenderer } from "echarts/renderers";
  import type { CategorySpend } from "../analytics/aggregates";
  import { labelCategory } from "../categories";
  import { ledger } from "../store/ledger.svelte";
  import { formatInrMajor } from "../format/money";
  import { onDestroy, onMount } from "svelte";

  echarts.use([PieChart, TooltipComponent, LegendComponent, CanvasRenderer]);

  type Props = {
    title: string;
    takeaway: string;
    spends: CategorySpend[];
  };

  let { title, takeaway, spends }: Props = $props();

  let chartEl: HTMLDivElement | undefined = $state();
  let chart: echarts.ECharts | null = null;

  function themeColor(name: string): string {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  }

  function renderChart(): void {
    if (chartEl === undefined) {
      return;
    }
    if (chart === null) {
      chart = echarts.init(chartEl);
    }
    const palette: string[] = [
      "--c-accent-default",
      "--c-brand-marigold",
      "--c-cat-groceries",
      "--c-cat-shopping",
      "--c-cat-bills",
      "--c-cat-entertainment",
    ].map(themeColor);
    chart.setOption({
      color: palette,
      tooltip: {
        trigger: "item",
        formatter: (params: { name: string; value: number; percent: number }) =>
          `${params.name}: ${formatInrMajor(params.value)} (${params.percent}%)`,
      },
      series: [
        {
          type: "pie",
          radius: ["42%", "68%"],
          avoidLabelOverlap: true,
          label: { show: false },
          itemStyle: {
            borderColor: themeColor("--c-surface-raised"),
            borderWidth: 2,
          },
          data: spends.map((item) => ({
            name: labelCategory(item.categoryId, ledger.categories),
            value: item.amountMinor,
          })),
        },
      ],
    });
  }

  onMount(() => {
    renderChart();
    const onResize = (): void => chart?.resize();
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  });

  $effect(() => {
    spends;
    renderChart();
  });

  onDestroy(() => {
    chart?.dispose();
    chart = null;
  });
</script>

<section class="panel chart-panel">
  <h2 class="section-title">{title}</h2>
  <p class="takeaway">{takeaway}</p>
  {#if spends.length > 0}
    <div class="chart" bind:this={chartEl} role="img" aria-label={takeaway}></div>
    <div class="table-scroll">
      <table class="data-table">
        <caption class="sr-only">Category spend breakdown</caption>
        <thead>
          <tr>
            <th scope="col">Category</th>
            <th scope="col">Spend</th>
          </tr>
        </thead>
        <tbody>
          {#each spends as item}
            <tr>
              <td>{labelCategory(item.categoryId, ledger.categories)}</td>
              <td class="tabular">{formatInrMajor(item.amountMinor)}</td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}
</section>

<style>
  .takeaway {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--c-text-secondary);
  }

  .chart {
    width: 100%;
    height: min(240px, 50vw);
    margin-bottom: calc(var(--space) * 2);
  }
</style>
