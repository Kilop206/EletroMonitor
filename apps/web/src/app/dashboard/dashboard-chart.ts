import { afterNextRender, ChangeDetectionStrategy, Component, DestroyRef, effect, ElementRef, inject, input, viewChild } from '@angular/core';
import { BarChart, BarSeriesOption, HeatmapChart, LineChart, LineSeriesOption } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent, VisualMapComponent } from 'echarts/components';
import { EChartsCoreOption, EChartsType, init, use } from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import { Preferences } from '../preferences';
import { dashboardCopy } from './dashboard-copy';
import { Plot } from './dashboard-data';

use([BarChart, HeatmapChart, LineChart, GridComponent, LegendComponent, TooltipComponent, VisualMapComponent, CanvasRenderer]);

@Component({
  selector: 'em-dashboard-chart',
  template: `<div class="dashboard-chart-scroll" aria-hidden="true"><div #canvas class="dashboard-chart-canvas" [style.height.px]="height()"></div></div>`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardChart {
  readonly plot = input.required<Plot>();
  private readonly preferences = inject(Preferences);
  private readonly canvas = viewChild.required<ElementRef<HTMLDivElement>>('canvas');
  private instance?: EChartsType;
  private observer?: ResizeObserver;

  constructor() {
    afterNextRender(() => {
      const element = this.canvas().nativeElement;
      this.instance = init(element, undefined, { renderer: 'canvas' });
      this.observer = new ResizeObserver(() => this.instance?.resize());
      this.observer.observe(element);
      this.render();
    });
    effect(() => this.render());
    inject(DestroyRef).onDestroy(() => {
      this.observer?.disconnect();
      this.instance?.dispose();
    });
  }

  protected height(): number {
    return this.plot().kind === 'rank' ? Math.max(295, this.plot().rows.length * 34 + 54) : 310;
  }

  private render(): void {
    const plot = this.plot();
    const locale = this.preferences.locale();
    const copy = dashboardCopy[locale];
    const dark = this.preferences.dark();
    const primary = dark ? '#78d5ac' : '#14785d';
    const previous = dark ? '#dcb783' : '#986128';
    const lineColor = dark ? '#3b5046' : '#dbe7df';
    const textColor = dark ? '#d9e9df' : '#3f554a';
    const number = new Intl.NumberFormat(locale, { maximumFractionDigits: 3 });
    const labels = plot.rows.map((row) => row.label);
    const values = plot.rows.map((row) => row.value);
    const category = { type: 'category', axisTick: { show: false }, axisLine: { lineStyle: { color: lineColor } },
      axisLabel: { color: textColor, hideOverlap: true, margin: 10 } };
    const quantity = { type: 'value', splitLine: { lineStyle: { color: lineColor } },
      axisLabel: { color: textColor, formatter: (value: number) => number.format(value) } };
    const base: EChartsCoreOption = {
      animation: false,
      textStyle: { fontFamily: 'system-ui, sans-serif', color: textColor },
      color: [primary, previous],
      grid: { left: 10, right: 16, top: plot.comparison ? 48 : 16, bottom: 10, containLabel: true },
      tooltip: { trigger: 'axis', renderMode: 'richText', confine: true,
        valueFormatter: (value: number) => Number.isFinite(value) ? `${number.format(value)} ${plot.unit}` : '—' },
    };
    if (plot.heat) {
      this.instance?.setOption({ ...base, grid: { left: 12, right: 12, top: 12, bottom: 50, containLabel: true },
        xAxis: { ...category, data: plot.heat.columns }, yAxis: { ...category, data: plot.heat.weekdays, inverse: true },
        tooltip: { show: false },
        visualMap: { min: 0, max: Math.max(.001, ...plot.heat.points.map((point) => point[2])), calculable: false, orient: 'horizontal',
          left: 'center', bottom: 10, textStyle: { color: textColor }, inRange: { color: dark ? ['#284239', primary] : ['#dcefe3', primary] } },
        series: [{ type: 'heatmap', data: plot.heat.points, itemStyle: { borderColor: dark ? '#1c2a23' : '#fff', borderWidth: 2 } }],
      }, true);
      return;
    }
    if (plot.kind === 'rank') {
      this.instance?.setOption({ ...base, xAxis: quantity,
        yAxis: { ...category, inverse: true, data: labels, axisLabel: { ...category.axisLabel, width: 130, overflow: 'truncate' } },
        series: [{ type: 'bar', data: values, barMaxWidth: 17, itemStyle: { borderRadius: [0, 4, 4, 0] } }],
      }, true);
      return;
    }
    const series: (BarSeriesOption | LineSeriesOption)[] = plot.kind === 'bars'
      ? [{ name: copy.nowPeriod, type: 'bar', data: values, barMaxWidth: 23, itemStyle: { borderRadius: [3, 3, 0, 0] } }]
      : [{ name: copy.nowPeriod, type: 'line', data: values, symbol: 'circle', symbolSize: 5,
        lineStyle: { width: 3 }, areaStyle: { opacity: .11 }, connectNulls: false }];
    if (plot.comparison) series.push({ name: copy.previousPeriod, type: 'line', data: plot.rows.map((row) => row.previous),
      symbol: 'circle', symbolSize: 4, lineStyle: { width: 2, type: 'dashed' }, connectNulls: false });
    this.instance?.setOption({ ...base,
      legend: { show: plot.comparison, top: 6, left: 13, textStyle: { color: textColor } },
      xAxis: { ...category, data: labels, boundaryGap: plot.kind === 'bars' }, yAxis: quantity, series,
    }, true);
  }
}
