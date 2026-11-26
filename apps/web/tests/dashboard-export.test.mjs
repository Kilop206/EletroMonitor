import { strict as assert } from 'node:assert';
import test from 'node:test';
import { makeCsv } from '../src/app/dashboard/dashboard-export.ts';

test('exports the applied scope, values and underlying timestamps while neutralizing spreadsheet formulas', () => {
  const csv = makeCsv({
    organization: '=1+1', scope: 'Sala "A"', analysis: 'voltage', from: '2026-11-25T01:00:00-03:00',
    to: '2026-11-26T01:00:00-03:00', timezone: 'America/Sao_Paulo', simulated: true,
  }, { kind: 'line', unit: 'V', comparison: true, rows: [
    { key: 'a', label: '  @SUM(1,2)', value: -10.2, previous: null, coverage: 0.5, from: '2026-11-25T01:00:00-03:00' },
    { key: 'b', label: 'Leitura ausente', value: null, previous: 0, previousFrom: '2026-11-24T01:00:00-03:00' },
  ] });
  assert.equal(csv.charCodeAt(0), 0xfeff);
  assert.match(csv, /"'=1\+1","Sala ""A""","voltage","2026-11-25T01:00:00-03:00","2026-11-26T01:00:00-03:00","America\/Sao_Paulo",true/);
  assert.ok(csv.includes(`"'  @SUM(1,2)","V",-10.2,0.5,,,\r\n`));
  assert.match(csv, /"Leitura ausente","V",,,"2026-11-24T01:00:00-03:00",,0\r\n/);
});
