import {
  _electron,
  expect,
  test as base,
  type ElectronApplication,
  type Page,
} from '@playwright/test';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, realpathSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, join } from 'node:path';

export interface Running {
  app: ElectronApplication;
  page: Page;
  userData: string;
}

export const desktopDirectory = join(import.meta.dirname, '..');

export async function launch(
  userData: string,
  environment: Record<string, string> = {},
): Promise<Running> {
  const app = await _electron.launch({
    args: [desktopDirectory, `--user-data-dir=${userData}`],
    // Configuração pessoal falsa: os testes nunca leem a do usuário.
    env: { ...process.env, CLAUDE_CONFIG_DIR: join(userData, 'claude'), ...environment } as Record<
      string,
      string
    >,
  });
  return { app, page: await app.firstWindow(), userData };
}

export const test = base.extend<{ temp: string; running: Running }>({
  // eslint-disable-next-line no-empty-pattern
  temp: async ({}, use, testInfo) => {
    const directory = realpathSync.native(mkdtempSync(join(tmpdir(), 'aiw-e2e-')));
    await use(directory);
    const log = join(directory, 'perfil/data/logs/desktop.log');
    if (testInfo.status !== testInfo.expectedStatus && existsSync(log)) {
      await testInfo.attach('desktop.log', { body: readFileSync(log), contentType: 'text/plain' });
    }
    rmSync(directory, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 });
  },
  running: async ({ temp }, use) => {
    const running = await launch(join(temp, 'perfil'));
    await use(running);
    await running.app.close().catch(() => undefined);
  },
});

/** Substitui só o seletor nativo; todo o resto do caminho é o real. */
export const answerPicker = (app: ElectronApplication, path: string) =>
  app.evaluate(({ dialog }, chosen) => {
    dialog.showOpenDialog = async () => ({ canceled: false, filePaths: [chosen] });
  }, path);

/** Adiciona um projeto individual pelo fluxo real da interface. */
export async function addProject({ app, page }: Running, path: string): Promise<void> {
  await expect(page.getByText('Serviço local ativo')).toBeVisible({ timeout: 30_000 });
  await answerPicker(app, path);
  await page.getByRole('button', { name: 'Adicionar' }).click();
  await page.getByRole('button', { name: /^Um projeto/ }).click();
  await expect(
    page.getByRole('heading', { level: 2, name: basename(path), exact: true }),
  ).toBeVisible();
}

/** Abre uma seção da aba Claude Code do projeto selecionado. */
export async function openSection(page: Page, name: string): Promise<void> {
  await page.getByRole('tab', { name: 'Claude Code' }).click();
  await page.getByRole('navigation', { name: 'Claude Code' }).getByRole('button', { name }).click();
}

export function backendPid(userData: string): number {
  const log = readFileSync(join(userData, 'data/logs/desktop.log'), 'utf8');
  return Number([...log.matchAll(/iniciando \(pid (\d+)\)/g)].at(-1)?.[1]);
}

export function isRunning(pid: number): boolean {
  try {
    process.kill(pid, 0);
    return true;
  } catch {
    return false;
  }
}

export const forceKill = (pid: number) =>
  process.platform === 'win32'
    ? spawnSync('taskkill', ['/F', '/PID', String(pid)])
    : process.kill(pid, 'SIGKILL');
