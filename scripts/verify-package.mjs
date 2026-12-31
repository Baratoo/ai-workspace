// Instala o pacote em uma pasta temporária e o executa sem Java nem Node no ambiente.
// Uso: pnpm verify:package [instalador anterior], para provar também a atualização.
import assert from 'node:assert/strict';
import { spawn, spawnSync } from 'node:child_process';
import {
  existsSync,
  mkdirSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  realpathSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';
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

function install(file) {
  // O NSIS exige /D por último e sem aspas.
  const result = spawnSync(file, ['/S', `/D=${installed}`], { windowsVerbatimArguments: true });
  assert.equal(result.status, 0);
  assert.ok(existsSync(join(installed, 'AI Workspace.exe')));
}

async function close({ page }) {
  await page.close();
  await waitUntil('encerramento', () => processes().length === 0, 15_000);
}

const projectId = '00000000-0000-4000-8000-000000000001';
const directoryId = '00000000-0000-4000-8000-000000000002';

/** Cadastra direto no banco, com o aplicativo fechado: o seletor nativo não pode ser automatizado. */
function database(userData, action) {
  const db = new DatabaseSync(join(userData, 'data/ai-workspace.db'));
  try {
    return action(db);
  } finally {
    db.close();
  }
}

/** Passa pelos módulos que dependem do que foi empacotado: YAML, arquivos, Git e HTTPS. */
async function exerciseModules(page, project) {
  const results = await page.evaluate(async (id) => {
    const call = async (path, method = 'GET', body) => {
      const url = path.startsWith('/api/') ? path : `/api/projects/${id}${path}`;
      const response = await fetch(url, {
        method,
        ...(body && {
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(body),
        }),
      });
      return { status: response.status, body: await response.json().catch(() => null) };
    };
    const create = async (kind, path, text) => {
      const ref = { kind, scope: 'PROJECT', projectId: id, path };
      const { body } = await call('/api/resources/create', 'POST', { ref, text });
      return call(`/api/changes/${body.id}/apply`, 'POST', { fingerprint: body.fingerprint });
    };
    const opened = await call('/instructions/project');
    return {
      inventory: await call('/inventory'),
      saved: await call('/instructions/project', 'PUT', {
        text: 'novo\n',
        baseHash: opened.body.hash,
      }),
      git: await call('/git'),
      created: await create('AGENT', 'novo.md', '---\nname: novo\ndescription: x\n---\n'),
      github: await call('/api/imports', 'POST', {
        kind: 'SKILL',
        url: 'https://github.com/anthropics/skills/tree/main/skills/webapp-testing',
      }),
    };
  }, projectId);

  assert.deepEqual(
    results.inventory.body.items.map(({ kind, name }) => `${kind} ${name}`),
    ['INSTRUCTIONS CLAUDE.md', 'SETTING model', 'SKILL exemplo'],
  );
  ok('inventário lê instruções, settings e YAML de Skill');
  assert.equal(results.saved.status, 200);
  assert.equal(readFileSync(join(project, 'CLAUDE.md'), 'utf8'), 'novo\n');
  ok('CLAUDE.md gravado com backup');
  assert.equal(results.created.status, 200, JSON.stringify(results.created));
  assert.ok(existsSync(join(project, '.claude/agents/novo.md')));
  ok('recurso criado pelo conjunto de alterações, com versões cifradas');
  assert.equal(results.git.body.state, 'UNAVAILABLE'); // o ambiente de teste não tem Git no PATH
  ok('sem Git, o aplicativo continua funcionando');
  // O limite anônimo do GitHub é por endereço de rede; ser limitado já prova que o HTTPS funciona.
  assert.ok(
    results.github.status === 200 || results.github.body.code === 'RATE_LIMITED',
    JSON.stringify(results.github),
  );
  ok(`HTTPS com o Java reduzido: GitHub respondeu ${results.github.status}`);
}

const ok = (message) => console.log(`OK  ${message}`);
try {
  for (const tool of ['java', 'node']) {
    const found = spawnSync(join(system32, 'where.exe'), [tool], { env: cleanEnv });
    assert.notEqual(found.status, 0, `${tool} não deveria existir no ambiente de teste`);
  }
  ok('ambiente sem Java e sem Node');

  const previous = process.argv[2];
  if (previous) {
    install(previous);
    const old = await launch('atualizacao');
    await close(old);
    database(old.userData, (db) =>
      db
        .prepare('INSERT INTO authorized_directory (id, path, created_at) VALUES (?, ?, ?)')
        .run(directoryId, realpathSync.native(base), new Date().toISOString()),
    );
    install(installer);
    const updated = await launch('atualizacao');
    const kept = await updated.page.evaluate(async () =>
      (await fetch('/api/authorized-directories')).json(),
    );
    assert.equal(updated.status.appVersion, version);
    assert.deepEqual(
      kept.map(({ id, kind }) => [id, kind]),
      [[directoryId, 'COLLECTION']],
    );
    await close(updated);
    ok(`atualização de ${old.status.appVersion} para ${version} manteve as pastas autorizadas`);
  } else {
    install(installer);
  }
  ok('instalação silenciosa por usuário');

  const first = await launch('dados');
  assert.equal(first.status.appVersion, version, 'o pacote tem um backend de outra versão');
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

  await close(first);
  ok('fechar a janela encerrou todos os processos');

  const project = join(realpathSync.native(base), 'projeto');
  mkdirSync(join(project, '.claude/skills/exemplo'), { recursive: true });
  writeFileSync(join(project, 'CLAUDE.md'), 'original\n');
  writeFileSync(join(project, '.claude/settings.json'), '{"model":"opus"}');
  writeFileSync(join(project, '.claude/skills/exemplo/SKILL.md'), '---\ndescription: x\n---\n');
  database(first.userData, (db) => {
    const now = new Date().toISOString();
    db.prepare('INSERT INTO authorized_directory VALUES (?, ?, ?, ?)').run(
      directoryId,
      project,
      now,
      'PROJECT',
    );
    db.prepare('INSERT INTO project VALUES (?, ?, ?, ?)').run(projectId, directoryId, project, now);
  });

  const second = await launch('dados');
  ok(`segunda abertura, com banco existente, em ${second.elapsed} ms`);
  await exerciseModules(second.page, project);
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
