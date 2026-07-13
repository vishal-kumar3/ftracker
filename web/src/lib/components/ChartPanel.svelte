<script lang="ts">
  import * as echarts from "echarts/core";
  import { PieChart } from "echarts/charts";
  import { TooltipComponent, LegendComponent } from "echarts/components";
  import { CanvasRenderer } from "echarts/renderers";
  import type { CategorySpend } from "../analytics/aggregates";
  import { labelCategory } from "../categories";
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

  function renderChart(): void {
    if (chartEl === undefined) {
      return;
    }
    if (chart === null) {
      chart = echarts.init(chartEl);
    }
    chart.setOption({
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
          data: spends.map((item) => ({
            name: labelCategory(item.categoryId),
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

<section class="panel">
  <h2>{title}</h2>
  <p class="takeaway">{takeaway}</p>
  {#if spends.length > 0}
    <div class="chart" bind:this={chartEl} role="img" aria-label={takeaway}></div>
    <table>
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
            <td>{labelCategory(item.categoryId)}</td>
            <td class="tabular">{formatInrMajor(item.amountMinor)}</td>
          </tr>
        {/each}
      </tbody>
    </table>
  {/if}
</section>

<style>
  .panel {
    margin: calc(var(--space) * 3) 0;
  }

  h2 {
    margin: 0 0 var(--space);
    font-size: 1.05rem;
    font-weight: 600;
  }

  .takeaway {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--brand-on-surface-variant);
  }

  .chart {
    width: 100%;
    height: 240px;
    margin-bottom: calc(var(--space) * 2);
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

  td.tabular {
    text-align: right;
  }

  th:last-child {
    text-align: right;
  }
</style>
