import AxeBuilder from '@axe-core/playwright';
import { expect } from '@playwright/test';
import { spawnSync } from 'node:child_process';
import { mkdirSync, readdirSync, readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { join } from 'node:path';
import { addProject, desktopDirectory, launch, test } from './app';

const TOKEN = 'ghu_segredoDoTeste';
const REFRESH = 'ghr_segredoDoTeste';
const sha = 'a'.repeat(40);
const date = '2026-12-30T12:00:00Z';
const url = 'https://github.com/dona/privado';

/** GitHub falso: login por código e um repositório que só existe para quem se identifica. */
async function fakeGitHub() {
  const state = { confirmed: false, anonymous: 0 };
  const repository = {
    owner: { login: 'dona' },
    name: 'privado',
    private: true,
    archived: false,
    default_branch: 'main',
    pushed_at: date,
    html_url: url,
  };
  const user = { login: 'dona' };
  const answers: Record<string, unknown> = {
    '/user': user,
    '/user/repos': [repository],
    '/repos/dona/privado/pulls': [
      {
        id: 1,
        number: 7,
        title: 'Corrige a baixa de títulos',
        user,
        created_at: date,
        state: 'open',
        head: { ref: 'baixa', sha },
        base: { ref: 'main' },
        html_url: `${url}/pull/7`,
      },
    ],
    [`/repos/dona/privado/commits/${sha}/check-runs`]: {
      check_runs: [
        { id: 1, name: 'build', status: 'completed', conclusion: 'success', html_url: url },
      ],
    },
    [`/repos/dona/privado/commits/${sha}/status`]: { statuses: [] },
    '/repos/dona/privado/actions/runs': {
      workflow_runs: [
        {
          id: 1,
          name: 'CI',
          display_title: 'Corrige a baixa',
          actor: user,
          created_at: date,
          status: 'completed',
          conclusion: 'failure',
          head_branch: 'baixa',
          head_sha: sha,
          html_url: url,
        },
      ],
    },
  };
  const server = createServer((request, response) => {
    const { pathname } = new URL(request.url ?? '/', 'http://x');
    const json = (status: number, body: unknown) =>
      response
        .writeHead(status, {
          'Content-Type': 'application/json',
          'X-RateLimit-Limit': '5000',
          'X-RateLimit-Remaining': '4990',
          'X-RateLimit-Reset': String(Math.floor(Date.now() / 1000) + 3600),
        })
        .end(JSON.stringify(body));
    if (pathname === '/login/device/code') {
      return json(200, { device_code: 'dc', user_code: 'WDJB-MJHT', expires_in: 900, interval: 1 });
    }
    if (pathname === '/login/oauth/access_token') {
      return json(
        200,
        state.confirmed
          ? { access_token: TOKEN, expires_in: 28800, refresh_token: REFRESH }
          : { error: 'authorization_pending' },
      );
    }
    if (request.headers.authorization !== `Bearer ${TOKEN}`) {
      state.anonymous += 1;
      return json(404, { message: 'Not Found' });
    }
    const answer = answers[pathname];
    return answer ? json(200, answer) : json(404, { message: 'Not Found' });
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  return { server, state, url: `http://127.0.0.1:${(server.address() as AddressInfo).port}` };
}

test('conecta por código, consulta e desconecta sem expor o token', async ({ temp }) => {
  const github = await fakeGitHub();
  const userData = join(temp, 'perfil');
  const environment = { AIW_GITHUB_URL: github.url };
  let running = await launch(userData, environment);
  try {
    let { page } = running;
    const seen: string[] = [];
    page.on('console', (message) => seen.push(message.text()));

    const project = join(temp, 'financeiro');
    mkdirSync(project);
    spawnSync('git', ['init', '-b', 'main', project]);
    spawnSync('git', ['-C', project, 'remote', 'add', 'origin', `${url}.git`]);
    await addProject(running, project);

    // Sem conta, o repositório privado não existe para o aplicativo.
    await page.getByRole('tab', { name: 'GitHub' }).click();
    await expect(page.getByRole('alert')).toContainText('conecte a conta');
    expect(github.state.anonymous).toBeGreaterThan(0);

    const audit = async () => {
      const found = [];
      for (const colorScheme of ['light', 'dark'] as const) {
        await page.emulateMedia({ colorScheme });
        const { violations } = await new AxeBuilder({ page }).setLegacyMode().analyze();
        found.push(...violations.map(({ id, nodes }) => `${id}: ${nodes[0]?.html}`));
      }
      return found;
    };
    const capture = (name: string) =>
      page.screenshot({ path: join(desktopDirectory, `test-results/visual/${name}.png`) });

    await page.getByRole('button', { name: 'Conectar conta' }).click();
    await expect(page.getByLabel('Client ID')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('github-conectar');
    await page.getByLabel('Client ID').fill('Iv23liExemplo123');
    await page.getByRole('button', { name: 'Conectar', exact: true }).click();
    await expect(page.getByText('WDJB-MJHT')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('github-codigo');

    github.state.confirmed = true;
    await expect(page.getByRole('heading', { name: 'Conectado como dona' })).toBeVisible({
      timeout: 15_000,
    });
    expect(await audit()).toEqual([]);
    await capture('github-conta');
    await page.getByRole('button', { name: /^privado/ }).click();
    await expect(page.getByText('Corrige a baixa de títulos')).toBeVisible();
    await expect(page.getByText(/Restam 4990 de 5000/)).toBeVisible();
    await page.getByRole('button', { name: /^Verificações/ }).click();
    await expect(page.getByText(/build, aprovado/)).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('github-repositorio');
    await page.getByRole('button', { name: 'Actions' }).click();
    await expect(page.getByText('falhou')).toBeVisible();

    // A interface não obtém o token por nenhum caminho que tem.
    const exposed = await page.evaluate(async () => {
      const desktop = (window as unknown as { desktop: { getGitHub(): Promise<unknown> } }).desktop;
      const answer = await fetch('/api/github/repositories?page=1');
      return JSON.stringify([
        await desktop.getGitHub(),
        [...answer.headers],
        await answer.text(),
        document.documentElement.outerHTML,
        { ...localStorage },
      ]);
    });
    expect(exposed + seen.join()).not.toContain('segredoDoTeste');

    // A conta continua conectada na próxima abertura.
    await running.app.close();
    running = await launch(userData, environment);
    page = running.page;
    await expect(page.getByText('Serviço local ativo')).toBeVisible({ timeout: 30_000 });
    await page.getByRole('tab', { name: 'GitHub' }).click();
    await expect(page.getByText('Corrige a baixa de títulos')).toBeVisible();
    await page.setViewportSize({ width: 820, height: 520 });
    expect(await audit()).toEqual([]);
    await capture('github-projeto-minimo');

    // Nada em texto simples no perfil: arquivo cifrado, banco, logs e cache da rede.
    const leaks = () =>
      readdirSync(userData, { recursive: true, withFileTypes: true })
        .filter((file) => file.isFile())
        .map((file) => join(file.parentPath, file.name))
        .filter((file) => {
          try {
            return readFileSync(file).includes('segredoDoTeste');
          } catch {
            return false; // em uso exclusivo pelo Chromium; conferido de novo depois de fechar
          }
        });
    expect(readdirSync(userData)).toContain('github-token');
    expect(leaks()).toEqual([]);

    await page.getByRole('button', { name: 'GitHub', exact: true }).click();
    await page.getByRole('button', { name: 'Desconectar' }).click();
    await page.getByRole('button', { name: 'Desconectar' }).click();
    await expect(page.getByLabel('Client ID')).toHaveValue('Iv23liExemplo123');
    expect(readdirSync(userData)).not.toContain('github-token');
    await running.app.close();
    expect(leaks()).toEqual([]);
  } finally {
    await running.app.close().catch(() => undefined);
    github.server.close();
  }
});
