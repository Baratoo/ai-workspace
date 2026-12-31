// Instala o pacote em uma pasta temporária e o executa sem Java nem Node no ambiente.
// Uso: pnpm verify:package
import assert from 'node:assert/strict';
import { spawn, spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readdirSync, readFileSync, rmSync } from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { root } from './paths.mjs';

const { chromium } = createRequire(join(root, 'desktop/package.json'))('@playwright/test');
const release = join(root, 'desktop/release');
const { version } = JSON.parse(readFileSync(join(root, 'desktop/package.json'), 'utf8'));
const installer = join(release, `AI-Workspace-Setup-${version}.exe`);
const base = mkdtempSync(join(tmpdir(), 'aiw-pkg-'));
const installed = join(base, 'app');
const system32 = join(process.env.SystemRoot, 'System32');

/** Ambiente mínimo do Windows: sem JAVA_HOME e com PATH só do sistema. */
const cleanEnv = Object.fromEntries(
  ['SystemRoot', 'SystemDrive', 'TEMP', 'TMP', 'USERPROFILE', 'APPDATA', 'LOCALAPPDATA', 'ComSpec']
    .map((name) => [name, process.env[name]])
    .concat([['PATH', system32]]),
);

const powershell = (script) =>
  spawnSync('powershell.exe', ['-NoProfile', '-Command', script], {
    encoding: 'utf8',
  }).stdout.trim();
const processes = () =>
  powershell(
    `Get-CimInstance Win32_Process | Where-Object { $_.ExecutablePath -like '${installed}*' } | ForEach-Object { $_.Name + '|' + $_.ProcessId + '|' + $_.CommandLine }`,
  )
    .split(/\r?\n/)
    .filter(Boolean);

async function waitUntil(description, check, timeout = 30_000) {
  const limit = Date.now() + timeout;
  while (Date.now() < limit) {
    const value = await check();
    if (value) return value;
    await sleep(250);
  }
  throw new Error(`Tempo esgotado: ${description}`);
}

async function launch(name) {
  const userData = join(base, name);
  const portFile = join(userData, 'DevToolsActivePort');
  rmSync(portFile, { force: true }); // sobra da execução anterior
  const started = Date.now();
  const app = spawn(
    join(installed, 'AI Workspace.exe'),
    ['--remote-debugging-port=0', `--user-data-dir=${userData}`],
    { env: cleanEnv, stdio: 'ignore' },
  );
  await waitUntil('depuração disponível', () => existsSync(portFile));
  const port = readFileSync(portFile, 'utf8').split('\n')[0];
  const browser = await chromium.connectOverCDP(`http://127.0.0.1:${port}`);
  const page = await waitUntil('janela', () =>
    browser
      .contexts()[0]
      .pages()
      .find((candidate) => candidate.url().startsWith('app://bundle')),
  );
  const status = await waitUntil('API pronta', () =>
    page.evaluate(async () => {
      const response = await fetch('/api/system/status');
      return response.ok ? response.json() : null;
    }),
  );
  return { app, browser, page, status, userData, elapsed: Date.now() - started };
}

const ok = (message) => console.log(`OK  ${message}`);
try {
  for (const tool of ['java', 'node']) {
    const found = spawnSync(join(system32, 'where.exe'), [tool], { env: cleanEnv });
    assert.notEqual(found.status, 0, `${tool} não deveria existir no ambiente de teste`);
  }
  ok('ambiente sem Java e sem Node');

  // O NSIS exige /D por último e sem aspas.
  const install = spawnSync(installer, ['/S', `/D=${installed}`], {
    windowsVerbatimArguments: true,
  });
  assert.equal(install.status, 0);
  assert.ok(existsSync(join(installed, 'AI Workspace.exe')));
  ok('instalação silenciosa por usuário');

  const first = await launch('dados');
  assert.match(first.status.javaVersion, /^25\./);
  ok(`API pronta em ${first.elapsed} ms: ${JSON.stringify(first.status)}`);

  const java = processes().filter((line) => line.startsWith('java.exe'));
  assert.equal(java.length, 1);
  assert.doesNotMatch(java[0], /Bearer|token/i);
  ok('um processo Java, do runtime embutido, sem segredo na linha de comando');

  assert.ok(existsSync(join(first.userData, 'data/ai-workspace.db')));
  ok('banco SQLite criado na pasta de dados');

  const bridge = await first.page.evaluate(() => ({
    node: typeof globalThis.process + typeof globalThis.require,
    keys: Object.keys(globalThis.desktop).sort(),
  }));
  assert.equal(bridge.node, 'undefinedundefined');
  ok(`interface isolada; ponte expõe só: ${bridge.keys.join(', ')}`);

  await first.page.close();
  await waitUntil('encerramento', () => processes().length === 0, 15_000);
  ok('fechar a janela encerrou todos os processos');

  const second = await launch('dados');
  ok(`segunda abertura, com banco existente, em ${second.elapsed} ms`);
  spawnSync(join(system32, 'taskkill.exe'), ['/F', '/PID', String(second.app.pid)]);
  await waitUntil('fim do Java após queda', () => processes().length === 0, 15_000);
  ok('morte forçada do Electron não deixou processo Java');
} finally {
  for (const line of processes()) {
    spawnSync(join(system32, 'taskkill.exe'), ['/F', '/PID', line.split('|')[1]]);
  }
  const uninstaller = join(installed, 'Uninstall AI Workspace.exe');
  if (existsSync(uninstaller)) {
    spawnSync(uninstaller, ['/S']);
    // O desinstalador se copia e continua em segundo plano.
    await waitUntil('desinstalação', () => !existsSync(join(installed, 'AI Workspace.exe')));
    await waitUntil('limpeza', () => !existsSync(installed) || readdirSync(installed).length === 0);
    ok('desinstalação removeu o aplicativo');
  }
  rmSync(base, { recursive: true, force: true, maxRetries: 10, retryDelay: 500 });
}
process.exit(0);
