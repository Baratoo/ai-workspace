import { expect } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { answerPicker, test } from './app';

test.beforeEach(async ({ running: { page } }) => {
  await expect(page.getByText('Serviço local ativo')).toBeVisible({ timeout: 30_000 });
});

test('app:// não entrega arquivos fora do pacote', async ({ running: { page } }) => {
  const attempts = [
    '/../package.json',
    '/..%2f..%2fpackage.json',
    '/%2e%2e/%2e%2e/package.json',
    '/..%5c..%5cpackage.json',
    '/assets/..%2f..%2fmain.cjs',
    '/C:/Windows/win.ini',
    '/%43%3a/Windows/win.ini',
    '//C:/Windows/win.ini',
    '/index.html%00',
    '/index.html::$DATA',
    '/main.cjs',
    '/preload.cjs',
  ];
  const statuses = await page.evaluate(
    (paths) =>
      Promise.all(
        paths.map((path) =>
          fetch(`app://bundle${path}`).then(
            (response) => response.status,
            () => 'bloqueado',
          ),
        ),
      ),
    attempts,
  );
  expect(statuses).toEqual(attempts.map(() => 404));
});

test('a interface não alcança rotas fora da lista', async ({ running: { page }, temp }) => {
  const target = join(temp, 'alvo');
  mkdirSync(target);
  const result = await page.evaluate(async (path) => {
    const status = async (url: string, init?: RequestInit) => (await fetch(url, init)).status;
    return {
      authorize: await status('/api/authorized-directories', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ path }),
      }),
      unknown: await status('/api/actuator'),
      encoded: await status('/api/system%2fstatus'),
      directories: await (await fetch('/api/authorized-directories')).json(),
    };
  }, target);
  expect(result).toEqual({ authorize: 403, unknown: 403, encoded: 403, directories: [] });
});

test('a pasta autorizada não permite subir de nível', async ({ running: { app, page }, temp }) => {
  const project = join(temp, 'projeto');
  mkdirSync(project);
  writeFileSync(join(temp, 'segredo.txt'), 'segredo');
  await answerPicker(app, project);
  await page.getByRole('button', { name: 'Autorizar' }).click();
  await expect(page.getByText('Esta pasta está vazia.')).toBeVisible();

  const statuses = await page.evaluate(async () => {
    const [directory] = await (await fetch('/api/authorized-directories')).json();
    const paths = ['..', '../', '..\\', 'C:/Windows', '/', '//localhost/c$', 'NUL', '...', '.. '];
    return Promise.all(
      paths.map(async (path) => {
        const query = encodeURIComponent(path);
        const url = `/api/authorized-directories/${directory.id}/entries?path=${query}`;
        return (await fetch(url)).status;
      }),
    );
  });
  for (const status of statuses) expect([403, 404]).toContain(status);
});

test('a página não acessa rede, disco, Node nem abre janelas', async ({ running }) => {
  const { app, page } = running;
  const result = await page.evaluate(async () => {
    const blocked = (url: string) =>
      fetch(url).then(
        () => false,
        () => true,
      );
    const inline = document.createElement('script');
    inline.textContent = 'window.injected = true';
    document.head.append(inline);
    // O protocolo de depuração libera eval durante evaluate(); em outra tarefa vale a CSP real.
    const evalBlocked = await new Promise<boolean>((resolve) => {
      setTimeout(() => {
        try {
          new Function('return 1')();
          resolve(false);
        } catch {
          resolve(true);
        }
      });
    });
    return {
      internet: await blocked('https://example.com/'),
      loopback: await blocked('http://127.0.0.1:80/'),
      file: await blocked('file:///C:/Windows/win.ini'),
      inlineScript: 'injected' in window,
      evalBlocked,
      node: ['process', 'require', 'module', 'Buffer'].filter((name) => name in globalThis),
      popup: window.open('https://example.com/') === null,
      bridge: Object.keys(window['desktop' as keyof Window] as object).sort(),
    };
  });
  expect(result).toEqual({
    internet: true,
    loopback: true,
    file: true,
    inlineScript: false,
    evalBlocked: true,
    node: [],
    popup: true,
    bridge: ['chooseDirectory', 'getBackendState', 'onBackendState', 'openLogs', 'restartBackend'],
  });

  await page.evaluate(() => {
    location.href = 'https://example.com/';
  });
  await page.waitForTimeout(500);
  expect(page.url()).toBe('app://bundle/');
  expect(app.windows()).toHaveLength(1);
});
