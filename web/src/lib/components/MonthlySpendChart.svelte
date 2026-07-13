<script lang="ts">
  import * as echarts from "echarts/core";
  import { BarChart } from "echarts/charts";
  import { GridComponent, TooltipComponent } from "echarts/components";
  import { CanvasRenderer } from "echarts/renderers";
  import type { MonthSpend } from "../analytics/aggregates";
  import { formatInrMajor } from "../format/money";
  import { onDestroy, onMount } from "svelte";

  echarts.use([BarChart, GridComponent, TooltipComponent, CanvasRenderer]);

  type Props = {
    series: MonthSpend[];
    takeaway: string;
  };

  let { series, takeaway }: Props = $props();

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
      grid: { left: 48, right: 8, top: 16, bottom: 32 },
      tooltip: {
        trigger: "axis",
        formatter: (params: { name: string; value: number }[]) => {
          const point = params[0];
          if (point === undefined) {
            return "";
          }
          return `${point.name}: ${formatInrMajor(point.value)}`;
        },
      },
      xAxis: {
        type: "category",
        data: series.map((item) => item.label),
        axisTick: { show: false },
      },
      yAxis: {
        type: "value",
        axisLabel: {
          formatter: (value: number) => formatInrMajor(value),
        },
      },
      series: [
        {
          type: "bar",
          data: series.map((item) => item.amountMinor),
          itemStyle: { color: "#315c72" },
          barMaxWidth: 36,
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
    series;
    renderChart();
  });

  onDestroy(() => {
    chart?.dispose();
    chart = null;
  });
</script>

<section class="panel">
  <h2>Last 6 months</h2>
  <p class="takeaway">{takeaway}</p>
  {#if series.length > 0}
    <div class="chart" bind:this={chartEl} role="img" aria-label={takeaway}></div>
    <table>
      <caption class="sr-only">Monthly spend for the last 6 months</caption>
      <thead>
        <tr>
          <th scope="col">Month</th>
          <th scope="col">Spend</th>
        </tr>
      </thead>
      <tbody>
        {#each series as item}
          <tr>
            <td>{item.label}</td>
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
    height: 220px;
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
