import { randomUUID } from 'node:crypto';
import process from 'node:process';
import { expect, test } from '@playwright/test';

test('vincula e revoga um dispositivo MQTT no broker', async ({ page }) => {
  const email = process.env.AUTH_BOOTSTRAP_EMAIL;
  const password = process.env.AUTH_BOOTSTRAP_PASSWORD;
  if (!email || !password) throw new Error('Configure o bootstrap de uma pilha MQTT descartável');

  await page.goto('/entrar');
  await page.getByLabel('E-mail').fill(email);
  await page.getByLabel('Senha', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Entrar', exact: true }).click();
  await page.getByLabel('Nome da organização').fill(`Organização MQTT ${randomUUID()}`);
  await page.getByLabel('Fuso horário').fill('America/Sao_Paulo');
  await page.getByRole('button', { name: 'Criar organização' }).click();
  await page.getByRole('link', { name: 'Instalações', exact: true }).click();
  await page.getByRole('button', { name: 'Nova unidade' }).click();
  await page.getByLabel('Nome', { exact: true }).fill('Laboratório de teste');
  await page.getByLabel('Categoria da unidade').selectOption('LABORATORY');
  await page.getByRole('button', { name: 'Cadastrar instalação' }).click();
  await expect(page.getByRole('heading', { name: 'Laboratório de teste', exact: true })).toBeVisible();
  await page.getByRole('link', { name: 'Organização', exact: true }).click();
  await page.getByRole('link', { name: 'Dispositivos IoT', exact: true }).click();

  await page.getByRole('button', { name: 'Novo dispositivo' }).click();
  await page.getByLabel('ID MQTT', { exact: true }).fill('ESP32-TEST');
  await page.getByLabel('Nome do dispositivo').fill('Medidor de teste');
  await page.getByLabel('Instalação associada').selectOption({ label: 'Laboratório de teste · Unidade' });
  await page.getByRole('button', { name: 'Cadastrar dispositivo' }).click();
  await expect(page.getByRole('link', { name: 'Laboratório de teste' })).toBeVisible();

  await page.getByRole('button', { name: 'Emitir credencial' }).click();
  await expect(page.getByRole('heading', { name: 'Credencial emitida' })).toBeVisible();
  await page.getByRole('button', { name: 'Ocultar credencial' }).click();
  await expect(page.getByRole('heading', { name: 'Credencial emitida' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Consultar conexão' }).click();
  await expect(page.getByRole('status')).toContainText('Desconectado');
  await page.getByRole('button', { name: 'Revogar credencial' }).click();
  await expect(page.getByText('Credencial revogada no broker.')).toBeVisible();
});
