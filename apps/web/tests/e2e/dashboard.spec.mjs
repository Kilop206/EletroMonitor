import { readFile } from 'node:fs/promises';
import process from 'node:process';
import { expect, test } from '@playwright/test';

test('consulta, configura e exporta telemetria do painel com navegação responsiva', async ({ page }) => {
  const source = process.env.DASHBOARD_FIXTURE;
  test.skip(!source, 'Requer o cenário MQTT do painel na pilha de demonstração');
  const fixture = JSON.parse(await readFile(source, 'utf8'));
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (message) => {
    if (message.type() === 'error' && message.text().includes('Content Security Policy')) errors.push(message.text());
  });

  await page.goto('/entrar');
  await page.getByLabel('E-mail').fill(process.env.AUTH_BOOTSTRAP_EMAIL);
  await page.getByLabel('Senha', { exact: true }).fill(process.env.AUTH_BOOTSTRAP_PASSWORD);
  await page.getByRole('button', { name: 'Entrar', exact: true }).click();
  await expect(page).toHaveURL(/organizacoes$/);
  await page.goto(`/organizacoes/${fixture.organization}/painel`);
  await expect(page.getByRole('heading', { name: 'Painel energético' })).toBeVisible();
  await expect(page.getByText('Dados simulados', { exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Sem dados nesta análise' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Exportar CSV' })).toBeDisabled();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Ir ao conteúdo' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('#main-content')).toBeFocused();

  await page.getByText('Configurar cálculo', { exact: true }).click();
  await page.getByLabel('Dispositivo vinculado').selectOption(fixture.meter);
  await page.getByRole('button', { name: 'Definir referência' }).click();
  await expect(page.getByText('Medidor de referência definido.')).toBeVisible();
  await expect(page.getByText('0,23 kWh', { exact: true })).toBeVisible();
  await page.getByLabel('Início de vigência (UTC)').fill(fixture.tariffDate);
  await page.getByLabel('Valor por kWh').fill('0.8');
  await page.getByRole('button', { name: 'Cadastrar tarifa' }).click();
  await expect(page.getByText('Tarifa cadastrada.')).toBeVisible();
  await page.getByText('Configurar cálculo', { exact: true }).click();

  await page.locator('summary').filter({ hasText: 'Buscar escopo' }).click();
  await page.getByRole('searchbox', { name: 'Buscar escopo' }).fill('Escola do painel');
  await page.getByRole('button', { name: 'Buscar', exact: true }).click();
  await page.getByRole('combobox', { name: 'Escopo', exact: true }).selectOption({ label: 'Escola do painel · Unidade' });
  await page.getByLabel('Data inicial').fill(fixture.date);
  await page.getByLabel('Data final').fill(fixture.date);
  await page.getByRole('button', { name: 'Aplicar filtros' }).click();
  await expect(page.getByText('0,15 kWh', { exact: true })).toBeVisible();
  await expect(page.getByText(/R\$\s*0,12/)).toBeVisible();
  await page.getByRole('button', { name: 'Comparar período anterior' }).click();
  await expect(page.locator('em-dashboard-chart canvas').first()).toBeVisible();
  await page.getByText('Ver dados em tabela', { exact: true }).click();
  await expect(page.getByRole('columnheader', { name: /Período anterior/ })).toBeVisible();
  await expect(page.getByRole('cell', { name: '0,08', exact: true })).toBeVisible();

  const downloadEvent = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Exportar CSV' }).click();
  const download = await downloadEvent;
  const csv = await readFile(await download.path(), 'utf8');
  expect(csv).toContain('"Escola do painel · Unidade"');
  expect(csv).toContain('"consumption"');
  expect(csv).toContain('"America/Sao_Paulo",true');
  expect(csv).toContain('"kWh",0.15,');
  expect(csv).toContain(',0.08\r\n');

  for (const [mode, label] of [
    ['voltage', 'Histórico de tensão'], ['current', 'Histórico de corrente'], ['power', 'Histórico de potência ativa'],
    ['spaces', 'Consumo por ambiente'], ['equipment', 'Consumo por equipamento'], ['hourly', 'Consumo por horário'],
    ['peaks', 'Picos observados de potência'], ['costs', 'Distribuição dos custos'], ['heat', 'Mapa de calor energético'],
  ]) {
    await page.getByRole('combobox', { name: 'Análise', exact: true }).selectOption(mode);
    await expect(page.getByRole('heading', { name: label })).toBeVisible();
    await expect(page.locator('canvas').first()).toBeVisible();
  }
  await page.getByRole('combobox', { name: 'Tema', exact: true }).selectOption('dark');
  await page.getByRole('combobox', { name: 'Idioma', exact: true }).selectOption('en-US');
  await expect(page.getByRole('heading', { name: 'Energy dashboard' })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await expect(page.locator('html')).toHaveAttribute('lang', 'en-US');

  await page.setViewportSize({ width: 390, height: 844 });
  expect(await page.locator('html').evaluate((element) => element.scrollWidth)).toBeLessThanOrEqual(390);
  await page.route('**/energy/dashboard?*', (route) => route.fulfill({ status: 503, body: '{}' }));
  await page.getByRole('button', { name: 'Refresh data' }).click();
  await expect(page.getByRole('alert')).toContainText('Unable to load data');
  await page.unroute('**/energy/dashboard?*');
  await page.getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByText('Simulated data', { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await expect(page.getByRole('heading', { name: 'Energy dashboard' })).toBeVisible();
  expect(errors).toEqual([]);
});
