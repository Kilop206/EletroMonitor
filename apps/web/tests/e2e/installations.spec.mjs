import { randomUUID } from 'node:crypto';
import process from 'node:process';
import { expect, test } from '@playwright/test';

test('cadastra e configura a infraestrutura de uma escola', async ({ page }) => {
  const email = process.env.AUTH_BOOTSTRAP_EMAIL;
  const password = process.env.AUTH_BOOTSTRAP_PASSWORD;
  if (!email || !password) throw new Error('Use as credenciais do bootstrap de um ambiente de teste descartável');

  await page.goto('/entrar');
  await page.getByLabel('E-mail').fill(email);
  await page.getByLabel('Senha', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Entrar', exact: true }).click();
  await page.getByLabel('Nome da organização').fill(`Organização de teste ${randomUUID()}`);
  await page.getByLabel('Fuso horário').fill('America/Sao_Paulo');
  await page.getByRole('button', { name: 'Criar organização' }).click();
  await page.getByRole('link', { name: 'Instalações', exact: true }).click();

  await page.getByRole('button', { name: 'Nova unidade' }).click();
  await page.getByLabel('Nome', { exact: true }).fill('Escola de teste');
  await page.getByLabel('Categoria da unidade').selectOption('SCHOOL');
  await page.getByRole('button', { name: 'Cadastrar instalação' }).click();
  await expect(page.getByRole('heading', { name: 'Escola de teste', exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Configurar horário' }).click();
  await page.getByRole('button', { name: 'Adicionar horário semanal' }).click();
  await page.getByRole('group', { name: 'Horários semanais' }).getByLabel('Abertura').fill('22:00');
  await page.getByRole('group', { name: 'Horários semanais' }).getByLabel('Fechamento').fill('02:00');
  await page.getByRole('button', { name: 'Adicionar exceção' }).click();
  await page.getByRole('group', { name: 'Exceções por data' }).getByLabel('Data', { exact: true }).fill('2026-12-08');
  await page.getByRole('button', { name: 'Salvar horário' }).click();
  await expect(page.getByText('Horário atualizado.')).toBeVisible();

  async function addChild(name, type, capacity) {
    await page.getByRole('button', { name: 'Nova instalação associada' }).click();
    if (type) await page.getByLabel('Tipo de instalação').selectOption(type);
    await page.getByLabel('Nome', { exact: true }).fill(name);
    if (capacity !== undefined) await page.getByLabel('Capacidade elétrica estimada (W)').fill(String(capacity));
    await page.getByRole('button', { name: 'Cadastrar instalação' }).click();
    await expect(page.getByRole('heading', { name, exact: true })).toBeVisible();
  }

  await addChild('Edifício principal');
  await addChild('Térreo', 'FLOOR');
  await addChild('Sala de aula');
  await addChild('Iluminação', 'CIRCUIT');
  await addChild('Luminária', undefined, 18);
  await expect(page.getByText('18 W', { exact: true })).toBeVisible();

  const preview = page.getByLabel('Data e hora no seu fuso local');
  await preview.fill('2026-12-01T01:00');
  await page.getByRole('button', { name: 'Verificar funcionamento' }).click();
  await expect(page.getByText('Em funcionamento pelo horário configurado.')).toBeVisible();
  await preview.fill('2026-12-08T01:00');
  await page.getByRole('button', { name: 'Verificar funcionamento' }).click();
  await expect(page.getByText('Fora do horário configurado.')).toBeVisible();

  await page.getByRole('button', { name: 'Arquivar instalação' }).click();
  await expect(page.getByText('Instalação arquivada.')).toBeVisible();
  await page.getByRole('link', { name: 'Nível superior' }).click();
  await expect(page.getByRole('heading', { name: 'Iluminação' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Luminária' })).toHaveCount(0);
  await page.getByLabel('Mostrar arquivados').check();
  await page.getByRole('link', { name: 'Luminária' }).click();
  await page.getByRole('button', { name: 'Restaurar instalação' }).click();
  await expect(page.getByText('Instalação restaurada.')).toBeVisible();
  await page.getByRole('button', { name: 'Carregar histórico' }).click();
  await expect(page.getByText('Arquivamento', { exact: true })).toBeVisible();
  await expect(page.getByText('Restauração', { exact: true })).toBeVisible();
});
