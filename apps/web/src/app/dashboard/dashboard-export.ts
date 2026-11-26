import type { Plot } from './dashboard-data';

export interface ExportMetadata {
  organization: string;
  scope: string;
  analysis: string;
  from: string;
  to: string;
  timezone: string;
  simulated: boolean;
}

type Cell = string | number | boolean | null | undefined;

function csvCell(value: Cell): string {
  if (value === null || value === undefined) return '';
  if (typeof value !== 'string') return String(value);
  const safe = /^[\t\r\n]|^[\s]*[=+\-@]/u.test(value) ? "'" + value : value;
  return '"' + safe.replaceAll('"', '""') + '"';
}

export function makeCsv(metadata: ExportMetadata, plot: Plot): string {
  const header = ['organization', 'scope', 'analysis', 'selected_from', 'selected_to', 'timezone', 'simulated',
    'interval_from', 'interval_to', 'label', 'unit', 'value', 'coverage', 'previous_from', 'previous_to', 'previous_value'];
  const rows: Cell[][] = plot.rows.map((row) => [
    metadata.organization, metadata.scope, metadata.analysis, metadata.from, metadata.to, metadata.timezone, metadata.simulated,
    row.from, row.to, row.label, plot.unit, row.value, row.coverage, row.previousFrom, row.previousTo, row.previous,
  ]);
  return '\ufeff' + [header, ...rows].map((row) => row.map(csvCell).join(',')).join('\r\n') + '\r\n';
}
