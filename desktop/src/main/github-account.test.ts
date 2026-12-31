import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { GitHubState } from '../shared/bridge';
import { GitHubAccount } from './github-account';

const CLIENT = 'Iv23liExemplo1234567';
const code = { device_code: 'dc', user_code: 'WDJB-MJHT', expires_in: 900, interval: 5 };
const granted = (n = 1) => ({
  access_token: `ghu_segredo${n}`,
  expires_in: 28800,
  refresh_token: `ghr_segredo${n}`,
});

let stored: string | undefined;
let clientId: string | null;
let states: GitHubState[];
let logs: string[];
/** Respostas do endereço de tokens, em ordem; a última se repete. */
let answers: (object | Error)[];
let polls: Record<string, string>[];
const secret = {
  read: async () => stored,
  write: vi.fn(async (text: string) => void (stored = text)),
  remove: async () => void (stored = undefined),
};
const request = vi.fn(async (url: string, init: RequestInit) => {
  expect(init.redirect).toBe('error');
  if (url === 'https://github.com/login/device/code') return Response.json(code);
  if (url === 'https://api.github.com/user') return Response.json({ login: 'dona' });
  expect(url).toBe('https://github.com/login/oauth/access_token');
  polls.push(JSON.parse(String(init.body)));
  const answer = answers.length > 1 ? answers.shift()! : answers[0]!;
  if (answer instanceof Error) throw answer;
  return Response.json(answer);
});

const create = () =>
  new GitHubAccount({
    secret,
    clientId: { get: () => clientId, set: (value) => (clientId = value) },
    fetch: request,
    log: (line) => logs.push(line),
    onState: (state) => states.push(state),
  });

const connected = async () => {
  const account = create();
  answers = [granted()];
  await account.connect(CLIENT);
  await vi.advanceTimersByTimeAsync(5_000);
  expect(account.state.status).toBe('connected');
  polls = [];
  return account;
};

beforeEach(() => {
  vi.useFakeTimers();
  request.mockClear();
  secret.write.mockClear();
  stored = undefined;
  clientId = null;
  states = [];
  logs = [];
  answers = [];
  polls = [];
});
afterEach(() => {
  expect(JSON.stringify([states, logs])).not.toMatch(/segredo|"dc"/);
  vi.useRealTimers();
});

describe('login por código', () => {
  it('espera a confirmação no intervalo pedido e guarda o acesso', async () => {
    const account = create();
    answers = [{ error: 'authorization_pending' }, { error: 'slow_down', interval: 10 }, granted()];
    await account.connect(CLIENT);
    expect(account.state).toMatchObject({ status: 'pending', userCode: 'WDJB-MJHT' });

    await vi.advanceTimersByTimeAsync(4_999);
    expect(polls).toHaveLength(0);
    await vi.advanceTimersByTimeAsync(1);
    expect(polls).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(5_000);
    expect(polls).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(9_999);
    expect(polls).toHaveLength(2);
    await vi.advanceTimersByTimeAsync(1);

    expect(account.state).toEqual({ status: 'connected', login: 'dona', clientId: CLIENT });
    expect(await account.token()).toBe('ghu_segredo1');
    expect(clientId).toBe(CLIENT);

    const reopened = create();
    await reopened.load();
    expect(await reopened.token()).toBe('ghu_segredo1');
  });

  it('continua esperando depois de uma queda de rede', async () => {
    const account = create();
    answers = [new Error('rede'), granted()];
    await account.connect(CLIENT);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(account.state.status).toBe('connected');
  });

  it('para ao cancelar, mesmo com a resposta a caminho', async () => {
    const account = create();
    answers = [granted()];
    await account.connect(CLIENT);
    account.cancel();
    await vi.advanceTimersByTimeAsync(60_000);
    expect(polls).toHaveLength(0);
    expect(account.state).toEqual({ status: 'disconnected', clientId: CLIENT, message: null });
    expect(stored).toBeUndefined();
  });

  it.each([
    ['access_denied', /negada/],
    ['expired_token', /venceu/],
    ['device_flow_disabled', /Enable Device Flow/],
    ['outro_erro', /não respondeu/],
  ])('explica %s', async (error, message) => {
    const account = create();
    answers = [{ error }];
    await account.connect(CLIENT);
    await vi.advanceTimersByTimeAsync(5_000);
    expect(account.state).toMatchObject({
      status: 'disconnected',
      message: expect.stringMatching(message),
    });
  });

  it('recusa Client ID malformado ou desconhecido', async () => {
    const account = create();
    await account.connect('com espaço e\nlinha');
    expect(request).not.toHaveBeenCalled();
    request.mockResolvedValueOnce(Response.json({ error: 'Not Found' }, { status: 404 }));
    await account.connect(CLIENT);
    expect(account.state).toMatchObject({ message: expect.stringMatching(/não reconhece/) });
    expect(clientId).toBeNull();
  });

  it('não conecta se o acesso não puder ser cifrado', async () => {
    const account = create();
    answers = [granted()];
    secret.write.mockRejectedValueOnce(new Error('sem proteção'));
    await account.connect(CLIENT);
    await vi.advanceTimersByTimeAsync(5_000);
    expect(account.state.status).toBe('disconnected');
    expect(await account.token()).toBeUndefined();
  });
});

describe('renovação', () => {
  const nearExpiry = () => vi.setSystemTime(Date.now() + 28_600_000);

  it('renova uma única vez para pedidos simultâneos', async () => {
    const account = await connected();
    answers = [granted(2)];
    nearExpiry();
    expect(await Promise.all([account.token(), account.token()])).toEqual([
      'ghu_segredo2',
      'ghu_segredo2',
    ]);
    expect(polls).toEqual([
      { client_id: CLIENT, grant_type: 'refresh_token', refresh_token: 'ghr_segredo1' },
    ]);
    expect(stored).toContain('ghr_segredo2');
  });

  it('pede nova conexão quando o GitHub recusa', async () => {
    const account = await connected();
    answers = [{ error: 'bad_refresh_token' }];
    nearExpiry();
    expect(await account.token()).toBeUndefined();
    expect(account.state).toMatchObject({ message: expect.stringMatching(/venceu/) });
    expect(stored).toBeUndefined();
  });

  it('mantém a conta quando a resposta não é uma recusa do GitHub', async () => {
    const account = await connected();
    nearExpiry();
    for (const [body, status] of [
      [{ message: 'rate limit' }, 403],
      [{ error: 'Not Found' }, 404],
    ] as const) {
      request.mockResolvedValueOnce(Response.json(body, { status }));
      expect(await account.token()).toBe('ghu_segredo1');
      expect(account.state.status).toBe('connected');
    }
  });

  it('mantém a conta quando falta rede', async () => {
    const account = await connected();
    answers = [new Error('rede')];
    nearExpiry();
    expect(await account.token()).toBe('ghu_segredo1');
    expect(account.state.status).toBe('connected');
  });

  it('não ressuscita o acesso se desconectar durante a renovação', async () => {
    const account = await connected();
    answers = [granted(2)];
    nearExpiry();
    const pending = account.token();
    await account.disconnect();
    expect(await pending).toBeUndefined();
    expect(stored).toBeUndefined();
  });
});
