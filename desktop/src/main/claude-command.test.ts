import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { expect, it } from 'vitest';
import {
  checkHttp,
  findClaude,
  missingFrom,
  registryValue,
  run,
  statusLines,
} from './claude-command';

const windows = process.platform === 'win32';
const name = windows ? 'claude.exe' : 'claude';

it('acha o Claude Code no PATH absoluto e, na falta, na extensão mais nova', () => {
  const home = mkdtempSync(join(tmpdir(), 'aiw-claude-'));
  const extension = (version: string) => {
    const folder = join(
      home,
      `.vscode/extensions/anthropic.claude-code-${version}/resources/native-binary`,
    );
    mkdirSync(folder, { recursive: true });
    writeFileSync(join(folder, name), '');
    return join(folder, name);
  };
  expect(findClaude({ PATH: 'relativo' }, home)).toBeUndefined();
  extension('2.1.9');
  const newest = extension('2.1.10');
  expect(findClaude({ PATH: 'relativo' }, home)).toBe(newest);
  writeFileSync(join(home, name), '');
  expect(findClaude({ PATH: home }, home)).toBe(join(home, name));
});

it('entrega os argumentos inteiros, sem shell', async () => {
  const json = '{"url":"https://x.dev/?a=\\"b\\"&c=%PATH%"} | calc';
  const { ok, output } = await run(
    process.execPath,
    ['-e', 'console.log(process.argv[1])', json],
    tmpdir(),
  );
  expect(ok).toBe(true);
  expect(output.trim()).toBe(json);
});

it('encerra o que demora demais', async () => {
  const { ok } = await run(process.execPath, ['-e', 'setTimeout(() => {}, 9000)'], tmpdir(), 200);
  expect(ok).toBe(false);
});

it('da saída do comando só passa a situação', () => {
  const output = 'banco:\n  Status: ✘ Failed\n  Issue: 401\n  Environment:\n    SENHA=abc\n';
  expect(statusLines(output)).toBe('Status: ✘ Failed\nIssue: 401');
  expect(statusLines('SENHA=abc')).toBeUndefined();
});

it('testa o endereço sem credenciais e sem seguir redirecionamento', async () => {
  const seen: string[] = [];
  let status = 200;
  const server = createServer((request, response) => {
    seen.push(`${request.method} ${request.url} ${request.headers.authorization ?? 'sem'}`);
    response.writeHead(status, { Location: '/outro' }).end('{}');
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const url = `http://127.0.0.1:${(server.address() as AddressInfo).port}/mcp`;
  try {
    expect(await checkHttp(url)).toBe('O servidor respondeu.');
    status = 401;
    expect(await checkHttp(url)).toContain('pede autenticação');
    status = 302;
    expect(await checkHttp(url)).toContain('302');
    expect(seen).toEqual(Array(3).fill('POST /mcp sem'));
  } finally {
    server.closeAllConnections();
    server.close();
  }
  expect(await checkHttp(url, 1000)).toBe('O servidor não respondeu.');
});

it('diz o que falta no ambiente, sem revelar valores', () => {
  const folder = mkdtempSync(join(tmpdir(), 'aiw-path-'));
  writeFileSync(join(folder, 'npx.CMD'), '');
  const environment = { PATH: folder, PATHEXT: '.EXE;.CMD', Token: 'segredo' };
  expect(
    missingFrom(environment, ['TOKEN', 'OUTRO'], ['npx', 'uvx', './local', '${X}/bin']),
  ).toEqual({ variables: ['OUTRO'], commands: ['uvx'] });
});

it('lê o valor do registro', () => {
  expect(
    registryValue(
      '\r\nHKEY_LOCAL_MACHINE\\X\r\n    Settings    REG_SZ    {"model": "opus"}\r\n\r\n',
    ),
  ).toBe('{"model": "opus"}');
  expect(registryValue('ERROR')).toBeNull();
});

it('nunca consulta um caminho de rede ao procurar programas', () => {
  const commands = ['\\\\servidor.invalid\\x\\y', '//servidor.invalid/x/y.exe', '\\\\?\\UNC\\s\\x'];
  const started = Date.now();
  expect(missingFrom({}, [], commands).commands).toEqual([]);
  expect(Date.now() - started).toBeLessThan(100);
});
