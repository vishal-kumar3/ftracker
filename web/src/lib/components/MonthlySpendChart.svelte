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
    const styles = getComputedStyle(document.documentElement);
    const primary: string = styles.getPropertyValue("--brand-primary").trim() || "#315c72";
    const muted: string =
      styles.getPropertyValue("--brand-on-surface-variant").trim() || "#40484d";
    const border: string = styles.getPropertyValue("--border").trim() || "#dce4e8";
    chart.setOption({
      grid: { left: 56, right: 8, top: 16, bottom: 32 },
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
        axisLine: { lineStyle: { color: border } },
        axisLabel: { color: muted },
      },
      yAxis: {
        type: "value",
        splitLine: { lineStyle: { color: border } },
        axisLabel: {
          color: muted,
          formatter: (value: number) => formatInrMajor(value),
        },
      },
      series: [
        {
          type: "bar",
          data: series.map((item) => item.amountMinor),
          itemStyle: { color: primary },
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

<section class="panel chart-panel">
  <h2 class="section-title">Last 6 months</h2>
  <p class="takeaway">{takeaway}</p>
  {#if series.length > 0}
    <div class="chart" bind:this={chartEl} role="img" aria-label={takeaway}></div>
    <div class="table-scroll">
      <table class="data-table">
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
    </div>
  {/if}
</section>

<style>
  .takeaway {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--brand-on-surface-variant);
  }

  .chart {
    width: 100%;
    height: min(220px, 48vw);
    margin-bottom: calc(var(--space) * 2);
  }
</style>
