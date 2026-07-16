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

  function themeColor(name: string, fallback: string): string {
    const value: string = getComputedStyle(document.documentElement)
      .getPropertyValue(name)
      .trim();
    return value.length > 0 ? value : fallback;
  }

  function renderChart(): void {
    if (chartEl === undefined) {
      return;
    }
    if (chart === null) {
      chart = echarts.init(chartEl);
    }
    const primary: string = themeColor("--brand-primary", "#315c72");
    const secondary: string = themeColor("--brand-secondary", "#52616a");
    // ponytail: calm brand-adjacent hexes; echarts canvas cannot resolve CSS color-mix
    const isDark: boolean = window.matchMedia("(prefers-color-scheme: dark)").matches;
    const palette: string[] = isDark
      ? [primary, secondary, "#8fb4c4", "#6f8f9c", "#c5d8e2", "#9aaeb8"]
      : [primary, secondary, "#4a7388", "#6d8793", "#8aa0ab", "#b7c5cc"];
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
            borderColor: themeColor("--brand-surface-elevated", "#ffffff"),
            borderWidth: 2,
          },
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
              <td>{labelCategory(item.categoryId)}</td>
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
    height: min(240px, 50vw);
    margin-bottom: calc(var(--space) * 2);
  }
</style>
