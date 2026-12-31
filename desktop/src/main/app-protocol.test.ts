import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { bundledAssets, createAppProtocolHandler } from './app-protocol';

const ID = '3f0c1f6e-8f5d-4a4b-9a51-0d3c5d1f2a77';
const callApi = vi.fn(async () => new Response('{}', { status: 200 }));
let base: string;
let handle: (request: Request) => Promise<Response>;

beforeEach(() => {
  callApi.mockClear();
  base = mkdtempSync(join(tmpdir(), 'aiw-assets-'));
  mkdirSync(join(base, 'renderer/assets'), { recursive: true });
  writeFileSync(join(base, 'renderer/index.html'), '<html>');
  writeFileSync(join(base, 'renderer/assets/app.js'), 'js');
  writeFileSync(join(base, 'segredo.txt'), 'segredo');
  handle = createAppProtocolHandler({ callApi, assets: bundledAssets(join(base, 'renderer')) });
});

afterEach(() => rmSync(base, { recursive: true }));

describe('arquivos da interface', () => {
  it('serve os arquivos do pacote com CSP restritiva', async () => {
    const response = await handle(new Request('app://bundle/'));
    expect(await response.text()).toBe('<html>');
    expect(response.headers.get('Content-Security-Policy')).toContain("default-src 'none'");
    expect((await handle(new Request('app://bundle/assets/app.js'))).status).toBe(200);
  });

  it.each([
    '/../segredo.txt',
    '/%2e%2e/segredo.txt',
    '/..%2fsegredo.txt',
    '/..%5csegredo.txt',
    '/assets/../../segredo.txt',
    '/assets/..%2f..%2fsegredo.txt',
    '/C:/Windows/win.ini',
    '//C:/Windows/win.ini',
    '/%5c%5cservidor/pasta',
    '/index.html%00.js',
    '/index.html::$DATA',
    '/assets',
    '/assets/',
  ])('nega %s', async (path) => {
    const response = await handle(new Request(`app://bundle${path}`));
    expect(response.status).toBe(404);
    expect(await response.text()).toBe('');
  });

  it('nega outros hosts e métodos de escrita', async () => {
    expect((await handle(new Request('app://outro/index.html'))).status).toBe(404);
    expect((await handle(new Request('app://bundle/', { method: 'POST' }))).status).toBe(405);
  });
});

describe('rotas da API', () => {
  it('encaminha somente o que está na lista, sem repassar cabeçalhos da interface', async () => {
    await handle(
      new Request(`app://bundle/api/projects/${ID}/entries?path=src`, {
        headers: { Authorization: 'Bearer falso' },
      }),
    );
    expect(callApi).toHaveBeenCalledExactlyOnceWith(`/api/projects/${ID}/entries?path=src`, {
      method: 'GET',
    });
  });

  it.each([
    ['POST', '/api/authorized-directories'],
    ['POST', '/api/projects/individual'],
    ['POST', '/api/personal-config'],
    ['POST', '/api/personal-config/write'],
    ['POST', '/api/imports/local'],
    ['POST', '/api/resources/export'],
    ['POST', '/api/templates/import'],
    ['POST', `/api/templates/${ID}/export`],
    ['GET', `/api/projects/${ID}/location`],
    ['PUT', '/api/system/status'],
    ['GET', '/api'],
    ['GET', '/api/'],
    ['GET', '/api/desconhecida'],
    ['GET', '/api/system/status/'],
    ['GET', '/api/system%2fstatus'],
    ['GET', '/api//system/status'],
    ['DELETE', '/api/authorized-directories/nao-e-uuid'],
    ['GET', `/api/projects/${ID}/entries/../../x`],
    ['GET', '/api/system/status/..;/x'],
  ])('nega %s %s sem chamar o backend', async (method, path) => {
    expect((await handle(new Request(`app://bundle${path}`, { method }))).status).toBe(403);
    expect(callApi).not.toHaveBeenCalled();
  });

  it('repassa só corpo JSON e dentro do limite', async () => {
    const send = (body: string, type = 'application/json') =>
      handle(
        new Request(`app://bundle/api/authorized-directories/${ID}/projects`, {
          method: 'POST',
          headers: { 'Content-Type': type },
          body,
        }),
      );
    expect((await send('{"paths":["a"]}')).status).toBe(200);
    const [, init] = callApi.mock.calls[0] as unknown as [string, RequestInit];
    expect(new TextDecoder().decode(init.body as Uint8Array)).toBe('{"paths":["a"]}');
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' });

    callApi.mockClear();
    expect((await send('x', 'text/plain')).status).toBe(415);
    expect((await send('x'.repeat(2 * 1024 * 1024 + 1))).status).toBe(413);
    expect(callApi).not.toHaveBeenCalled();
  });

  it('anexa o token do GitHub só às rotas que consultam o GitHub', async () => {
    const githubToken = vi.fn(async () => 'ghu_segredo');
    handle = createAppProtocolHandler({
      callApi,
      assets: bundledAssets(join(base, 'renderer')),
      githubToken,
    });
    const headers = async (path: string, init?: RequestInit) => {
      callApi.mockClear();
      await handle(new Request(`app://bundle${path}`, init));
      const [, sent] = callApi.mock.calls[0] as unknown as [string, RequestInit];
      return sent.headers;
    };
    const json = {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-GitHub-Token': 'da-interface' },
      body: '{}',
    };
    expect(await headers('/api/github/repositories/dona/repo/pulls?page=1')).toEqual({
      'X-GitHub-Token': 'ghu_segredo',
    });
    expect(await headers('/api/imports', json)).toEqual({
      'Content-Type': 'application/json',
      'X-GitHub-Token': 'ghu_segredo',
    });
    githubToken.mockClear();
    expect(await headers('/api/resources/save', json)).toEqual({
      'Content-Type': 'application/json',
    });
    expect(await headers(`/api/projects/${ID}/github`)).toBeUndefined();
    expect(githubToken).not.toHaveBeenCalled();
  });

  it('nega origem estranha', async () => {
    const request = new Request('app://bundle/api/system/status');
    vi.spyOn(request.headers, 'get').mockReturnValue('https://exemplo.com');
    expect((await handle(request)).status).toBe(403);
    expect(callApi).not.toHaveBeenCalled();
  });

  it('não vaza detalhes quando o backend falha', async () => {
    callApi.mockRejectedValueOnce(new Error('ECONNREFUSED 127.0.0.1:1234'));
    const response = await handle(new Request('app://bundle/api/system/status'));
    expect(response.status).toBe(502);
    expect(await response.text()).toBe('');
  });
});
