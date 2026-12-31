import { expect } from '@playwright/test';
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join } from 'node:path';
import {
  addProject,
  answerPicker,
  backendPid,
  desktopDirectory,
  forceKill,
  isRunning,
  launch,
  test,
} from './app';

const ready = 'Serviço local ativo';

test('adiciona um projeto, lista os arquivos e lembra dele ao reabrir', async ({ temp }) => {
  const project = join(temp, 'meu projeto');
  mkdirSync(join(project, 'src'), { recursive: true });
  writeFileSync(join(project, 'CLAUDE.md'), 'instruções');
  const userData = join(temp, 'perfil');

  const first = await launch(userData);
  await expect(first.page.getByText('Nenhum projeto ainda')).toBeVisible({ timeout: 30_000 });
  await addProject(first, project);
  await first.page.getByRole('tab', { name: 'Arquivos' }).click();
  await expect(first.page.getByText('CLAUDE.md')).toBeVisible();
  await first.page.getByRole('button', { name: 'src' }).click();
  await expect(first.page.getByText('Esta pasta está vazia.')).toBeVisible();

  const pid = backendPid(userData);
  expect(isRunning(pid)).toBe(true);
  await first.app.close();
  await expect.poll(() => isRunning(pid)).toBe(false);
  expect(existsSync(join(project, 'CLAUDE.md'))).toBe(true);

  const second = await launch(userData);
  await expect(second.page.getByRole('heading', { name: 'meu projeto' })).toBeVisible({
    timeout: 30_000,
  });
  await second.app.close();
});

test('recusa uma unidade inteira e explica o motivo', async ({ running: { app, page } }) => {
  await expect(page.getByText(ready)).toBeVisible({ timeout: 30_000 });
  await answerPicker(app, process.platform === 'win32' ? 'C:\\' : '/');
  await page.getByRole('button', { name: 'Adicionar' }).click();
  await page.getByRole('button', { name: /^Um projeto/ }).click();
  await expect(page.getByRole('alert')).toContainText('não a unidade inteira');
});

test('avisa quando o backend cai e consegue reiniciá-lo', async ({ running }) => {
  const { page, userData } = running;
  await expect(page.getByText(ready)).toBeVisible({ timeout: 30_000 });
  forceKill(backendPid(userData));
  await expect(page.getByRole('alert')).toContainText('parou de funcionar');
  await page.getByRole('button', { name: 'Reiniciar serviço' }).click();
  await expect(page.getByText(ready)).toBeVisible({ timeout: 30_000 });
});

test('avisa quando o backend não consegue iniciar', async ({ temp }) => {
  const userData = join(temp, 'perfil');
  mkdirSync(join(userData, 'data/ai-workspace.db'), { recursive: true }); // pasta no lugar do banco
  const { app, page } = await launch(userData);
  await expect(page.getByRole('alert')).toContainText('não iniciou', { timeout: 40_000 });
  await app.close();
});

test('a morte forçada do Electron encerra o backend', async ({ running }) => {
  const { app, page, userData } = running;
  await expect(page.getByText(ready)).toBeVisible({ timeout: 30_000 });
  const pid = backendPid(userData);
  // app.process() é um cmd.exe intermediário no Windows; o alvo é o processo principal.
  forceKill(await app.evaluate(() => process.pid));
  await expect.poll(() => isRunning(pid), { timeout: 15_000 }).toBe(false);
});

test('a segunda instância se encerra sem iniciar outro backend', async ({ running }) => {
  const { page, userData } = running;
  await expect(page.getByText(ready)).toBeVisible({ timeout: 30_000 });
  const pid = backendPid(userData);
  const electron = createRequire(import.meta.url)('electron') as unknown as string;
  const second = spawn(electron, [desktopDirectory, `--user-data-dir=${userData}`]);
  await new Promise((resolve) => second.once('exit', resolve));
  expect(backendPid(userData)).toBe(pid);
  await expect(page.getByText(ready)).toBeVisible();
});
