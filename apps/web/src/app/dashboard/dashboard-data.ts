import { DashboardCopy } from './dashboard-copy';
import { Locale } from '../preferences';

export const analyses = ['consumption', 'voltage', 'current', 'power', 'spaces', 'equipment', 'hourly', 'heat', 'peaks', 'costs'] as const;
export type Analysis = typeof analyses[number];
export type Grouping = 'HOUR' | 'DAY' | 'MONTH';
export type Preset = 'today' | 'week' | 'month' | 'year';
export type ScopeType = 'UNIT' | 'BUILDING' | 'FLOOR' | 'SPACE' | 'CIRCUIT' | 'EQUIPMENT' | 'DEVICE';
export interface Scope { id: string; name: string; type: ScopeType; installationId: string | null; context: string | null }
export interface ScopeOptions { items: Scope[]; hasMore: boolean }
export interface DateRange { from: string; through: string }
export interface Filter extends DateRange { scope: Scope | null }
export interface Totals {
  energyKwh: number | null;
  measuredKwh: number | null;
  estimatedKwh: number | null;
  variableCost: number | null;
  unpricedEnergyKwh: number | null;
  coveredMeterSeconds: number;
  expectedMeterSeconds: number;
  pricedMeterSeconds: number;
  coverage: number | null;
  complete: boolean;
}
interface Electrical {
  averageVoltage: number | null;
  averageCurrent: number | null;
  averageActivePower: number | null;
  peakActivePower: number | null;
}
interface Sample { eventAt: string; activePower: number | null; activePowerSource: 'REPORTED' | 'DERIVED' | 'ESTIMATED' | null }
interface Meter { deviceId: string; installationId: string | null; name: string; latestActiveSample: Sample | null; result: Totals }
interface Bucket { from: string; to: string; result: Totals; electrical: Electrical }
interface Summary {
  from: string; to: string; simulated: boolean; grouping: Grouping; timezone: string; currency: string | null;
  total: Totals; buckets: Bucket[]; meters: Meter[];
}
interface Place { id: string; type: ScopeType; name: string; spaceId: string | null; spaceName: string | null; spaceContext: string | null }
export interface DashboardReport {
  current: Summary;
  previous: Summary | null;
  comparisonLimited: boolean;
  presence: { online: number; offline: number; unknown: number; checkedAt: string };
  places: Place[];
}
export interface PlotRow {
  key: string;
  label: string;
  value: number | null;
  previous: number | null;
  from?: string;
  to?: string;
  previousFrom?: string;
  previousTo?: string;
  coverage?: number | null;
}
export interface Plot {
  kind: 'line' | 'bars' | 'rank' | 'heat';
  unit: string;
  rows: PlotRow[];
  comparison: boolean;
  heat?: { columns: string[]; weekdays: string[]; points: [number, number, number][] };
}

const millisecondsPerDay = 86_400_000;
const scopeLabels = { UNIT: 'unit', BUILDING: 'building', FLOOR: 'floor', SPACE: 'space', CIRCUIT: 'circuit', EQUIPMENT: 'asset', DEVICE: 'device' } as const;

export function labelScope(scope: Scope, copy: DashboardCopy): string {
  return [scope.name, copy[scopeLabels[scope.type]], scope.context].filter(Boolean).join(' · ');
}

export function todayInZone(zone: string): string {
  const parts = new Intl.DateTimeFormat('en', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts();
  return ['year', 'month', 'day'].map((part) => parts.find((item) => item.type === part)?.value).join('-');
}

export function period(preset: Preset, today: string): DateRange {
  const from = preset === 'today' ? today : preset === 'week' ? addDays(today, -6)
    : preset === 'month' ? today.slice(0, 7) + '-01' : today.slice(0, 4) + '-01-01';
  return { from, through: today };
}

function addDays(date: string, days: number): string {
  return new Date(Date.parse(date) + millisecondsPerDay * days).toISOString().slice(0, 10);
}

export function calendarDays(range: DateRange): number {
  return (Date.parse(range.through) - Date.parse(range.from)) / millisecondsPerDay + 1;
}

export function groupingFor(view: Analysis, range: DateRange): Grouping {
  const days = calendarDays(range);
  if (view === 'hourly' && days <= 31) return 'HOUR';
  if (view === 'heat') return 'DAY';
  return days === 1 ? 'HOUR' : days > 60 ? 'MONTH' : 'DAY';
}

export function latestPower(summary: Summary): { meter: Meter; sample: Sample } | null {
  let latest: { meter: Meter; sample: Sample } | null = null;
  for (const meter of summary.meters) {
    const sample = meter.latestActiveSample;
    if (sample?.activePower != null && (!latest || Date.parse(sample.eventAt) > Date.parse(latest.sample.eventAt))) latest = { meter, sample };
  }
  return latest;
}

export function makePlot(view: Analysis, report: DashboardReport, locale: Locale): Plot {
  const current = report.current;
  if (view === 'spaces' || view === 'equipment' || view === 'costs') {
    const rows = new Map<string, PlotRow>();
    const places = new Map(report.places.map((place) => [place.id, place]));
    for (const meter of current.meters) {
      const place = places.get(meter.installationId ?? '');
      const cost = view === 'costs';
      const key = cost ? meter.deviceId : view === 'spaces' ? place?.spaceId : place?.type === 'EQUIPMENT' ? place.id : null;
      const value = cost ? meter.result.variableCost : meter.result.energyKwh;
      if (!key || value === null) continue;
      const name = cost ? meter.name : view === 'spaces' ? [place?.spaceName, place?.spaceContext].filter(Boolean).join(' · ') : place?.name ?? meter.name;
      const existing = rows.get(key);
      rows.set(key, { key, label: name, value: (existing?.value ?? 0) + value, previous: null });
    }
    return { kind: 'rank', unit: view === 'costs' ? current.currency ?? '' : 'kWh', rows: [...rows.values()].sort((a, b) => (b.value ?? 0) - (a.value ?? 0)), comparison: false };
  }
  if (view === 'hourly') {
    const hours: (number | null)[] = Array.from({ length: 24 }, () => null);
    if (current.grouping === 'HOUR') {
      for (const bucket of current.buckets) {
        const hour = Number(bucket.from.slice(11, 13));
        if (bucket.result.energyKwh !== null) hours[hour] = (hours[hour] ?? 0) + bucket.result.energyKwh;
      }
    }
    return { kind: 'bars', unit: 'kWh', comparison: false, rows: hours.map((value, hour) => ({
      key: String(hour), label: String(hour).padStart(2, '0') + ':00', value, previous: null,
    })) };
  }
  const date = new Intl.DateTimeFormat(locale, { timeZone: current.timezone, ...(current.grouping === 'HOUR'
    ? { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' }
    : current.grouping === 'MONTH' ? { month: 'short', year: '2-digit' } : { day: '2-digit', month: 'short' }) });
  const comparison = view === 'consumption' && report.previous !== null && report.previous.buckets.some((item) => item.result.energyKwh !== null);
  const rows = current.buckets.map((bucket, index) => {
    const previous = comparison ? report.previous?.buckets[index] : undefined;
    const value = view === 'voltage' ? bucket.electrical.averageVoltage : view === 'current' ? bucket.electrical.averageCurrent
      : view === 'power' ? bucket.electrical.averageActivePower : view === 'peaks' ? bucket.electrical.peakActivePower
      : bucket.result.energyKwh;
    return { key: bucket.from, label: date.format(new Date(bucket.from)), value,
      previous: previous?.result.energyKwh ?? null, from: bucket.from, to: bucket.to, previousFrom: previous?.from,
      previousTo: previous?.to, coverage: bucket.result.coverage };
  });
  if (view === 'heat') return heatPlot(rows, locale);
  return { kind: view === 'peaks' ? 'bars' : 'line', rows, comparison, unit: view === 'voltage' ? 'V'
    : view === 'current' ? 'A' : view === 'power' || view === 'peaks' ? 'W' : 'kWh' };
}

function heatPlot(rows: PlotRow[], locale: Locale): Plot {
  const columns = new Map<string, number>();
  const points: [number, number, number][] = [];
  const date = new Intl.DateTimeFormat(locale, { timeZone: 'UTC', day: '2-digit', month: 'short' });
  const weekday = new Intl.DateTimeFormat(locale, { timeZone: 'UTC', weekday: 'short' });
  for (const row of rows) {
    if (!row.from) continue;
    const day = row.from.slice(0, 10);
    const y = (new Date(day).getUTCDay() + 6) % 7;
    const week = addDays(day, -y);
    if (!columns.has(week)) columns.set(week, columns.size);
    if (row.value !== null) points.push([columns.get(week) ?? 0, y, row.value]);
  }
  return { kind: 'heat', unit: 'kWh', rows, comparison: false, heat: { points, columns: [...columns.keys()].map((day) => date.format(new Date(day))),
    weekdays: Array.from({ length: 7 }, (_, day) => weekday.format(new Date(Date.UTC(2026, 10, 23 + day)))) } };
}
