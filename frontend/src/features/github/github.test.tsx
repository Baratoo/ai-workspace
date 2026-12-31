import { act, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it } from 'vitest';
import type { GitHubEntry } from '@/lib/api';
import { SkillSources } from '@/features/library/SkillSources';
import { fakeBackend, fakeDesktop, problem, renderAt } from '@/test-utils';
import { GitHubTab } from './GitHubTab';
import { GitHubView } from './GitHubView';

const connected = { status: 'connected', login: 'dona', clientId: 'Iv23liExemplo' } as const;
const limit = { total: 5000, remaining: 4990, resetAt: '2026-12-31T15:00:00Z' };
const sha = 'a'.repeat(40);
const entry = (extra: Partial<GitHubEntry>): GitHubEntry => ({
  id: '1',
  label: '#7',
  title: 'Corrige a baixa',
  author: 'dona',
  date: '2026-12-30T12:00:00Z',
  state: 'OPEN',
  detail: 'baixa para main',
  url: 'https://github.com/dona/repo/pull/7',
  sha,
  ...extra,
});
const page = <T,>(items: T[], more = false) => ({ items, more, limit });
const repository = {
  owner: 'dona',
  name: 'repo',
  description: '',
  isPrivate: true,
  archived: false,
  defaultBranch: 'main',
  pushedAt: '2026-12-30T12:00:00Z',
  url: 'https://github.com/dona/repo',
};
const base = '/api/github/repositories/dona/repo';

it('conecta por código, sem pedir senha nem token', async () => {
  const { desktop, notifyGitHub } = fakeDesktop();
  fakeBackend({ 'GET /api/github/repositories': () => page([repository]) });
  renderAt(<GitHubView />, { view: 'github' });
  await userEvent.click(await screen.findByRole('button', { name: 'Abrir cadastro no GitHub' }));
  const url = new URL(desktop.openGitHub.mock.calls[0]![0]);
  expect([...url.searchParams.values()].filter((value) => value === 'write')).toEqual([]);
  expect(url.searchParams.get('contents')).toBe('read');

  await userEvent.type(screen.getByLabelText('Client ID'), ' Iv23liExemplo ');
  await userEvent.click(screen.getByRole('button', { name: 'Conectar' }));
  expect(desktop.connectGitHub).toHaveBeenCalledWith('Iv23liExemplo');

  act(() =>
    notifyGitHub({
      status: 'pending',
      userCode: 'WDJB-MJHT',
      expiresAt: '2026-12-31T15:00:00Z',
    }),
  );
  expect(screen.getByText('WDJB-MJHT')).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Abrir página do GitHub' }));
  expect(desktop.openGitHub).toHaveBeenLastCalledWith('https://github.com/login/device');

  act(() => notifyGitHub(connected));
  expect(await screen.findByRole('heading', { name: 'Conectado como dona' })).toBeVisible();
  expect(await screen.findByRole('button', { name: /^repo/ })).toHaveTextContent('privado');
});

it('explica por que a conexão falhou', async () => {
  fakeDesktop({ status: 'disconnected', clientId: 'Iv23li', message: 'O código venceu.' });
  renderAt(<GitHubView />, { view: 'github' });
  expect(await screen.findByRole('alert')).toHaveTextContent('O código venceu.');
  expect(screen.getByLabelText('Client ID')).toHaveValue('Iv23li');
});

it('navega pelas listas, páginas, verificações e branches', async () => {
  const { desktop } = fakeDesktop(connected);
  const asked: string[] = [];
  fakeBackend({
    'GET /api/github/repositories': () => page([repository]),
    [`GET ${base}/pulls`]: ({ url }) => {
      asked.push(url.search);
      return page([entry({})], true);
    },
    [`GET ${base}/checks`]: ({ url }) => {
      expect(url.searchParams.get('sha')).toBe(sha);
      return page([
        entry({ id: 'c1', title: 'build', label: null, state: 'FAILURE', author: null }),
        entry({ id: 'c2', title: 'externo', label: null, url: 'https://ci.exemplo.com/1' }),
      ]);
    },
    [`GET ${base}/branches`]: () => page([entry({ title: 'nova', label: 'abc1234', state: null })]),
    [`GET ${base}/commits`]: ({ url }) => {
      asked.push(url.search);
      return page([]);
    },
    [`GET ${base}/runs`]: () => problem(429, 'O limite de consultas acabou.', 'RATE_LIMITED'),
  });
  renderAt(<GitHubView />, { view: 'github', repository: 'dona/repo' });

  const pull = await screen.findByRole('button', { name: /^Corrige a baixa/ });
  expect(pull).toHaveTextContent(/#7 aberto, dona, .*baixa para main/);
  expect(screen.getByText(/Restam 4990 de 5000/)).toBeVisible();
  await userEvent.click(pull);
  expect(desktop.openGitHub).toHaveBeenCalledWith('https://github.com/dona/repo/pull/7');

  await userEvent.click(screen.getByRole('button', { name: 'Verificações de Corrige a baixa' }));
  const checks = await screen.findByRole('list', { name: 'Verificações' });
  expect(within(checks).getByRole('button')).toHaveTextContent('build, falhou');
  expect(within(checks).getByText(/externo/)).toBeVisible();

  const panel = within(screen.getByRole('main'));
  await userEvent.click(panel.getByRole('button', { name: 'Próximos' }));
  expect(await panel.findByText('Página 2')).toBeVisible();
  await userEvent.selectOptions(panel.getByLabelText('Situação'), 'closed');
  expect(await panel.findByText('Página 1')).toBeVisible();
  expect(asked).toEqual(['?page=1&state=open', '?page=2&state=open', '?page=1&state=closed']);

  await userEvent.click(panel.getByRole('button', { name: 'Branches' }));
  await userEvent.click(await panel.findByRole('button', { name: 'Commits de nova' }));
  expect(await panel.findByText('Nenhum commit.')).toBeVisible();
  expect(asked.at(-1)).toBe('?page=1&branch=nova');

  await userEvent.click(panel.getByRole('button', { name: 'Actions' }));
  expect(await panel.findByRole('alert')).toHaveTextContent('O limite de consultas acabou.');
});

it('associa o projeto pelo endereço remoto, mesmo sem conta', async () => {
  fakeDesktop();
  fakeBackend({
    'GET /api/projects/p1/github': () => [
      { remote: 'origin', owner: 'dona', name: 'fork' },
      { remote: 'upstream', owner: 'dona', name: 'repo' },
    ],
    'GET /api/github/repositories/dona/fork/pulls': () => page([]),
    [`GET ${base}/pulls`]: () => page([entry({})]),
  });
  renderAt(<GitHubTab projectId="p1" />);
  expect(await screen.findByText('Nenhum Pull Request nesta situação.')).toBeVisible();
  expect(screen.getByText('Sem conta, só repositórios públicos')).toBeVisible();
  await userEvent.selectOptions(screen.getByLabelText('Repositório'), 'dona/repo');
  expect(await screen.findByText('Corrige a baixa')).toBeVisible();
});

it('avisa quando o projeto não está no GitHub', async () => {
  fakeDesktop();
  fakeBackend({ 'GET /api/projects/p1/github': () => [] });
  renderAt(<GitHubTab projectId="p1" />);
  expect(await screen.findByText(/não tem um endereço remoto/)).toBeVisible();
});

it('procura dentro das Skills só com a conta conectada', async () => {
  const { notifyGitHub } = fakeDesktop();
  const url = 'https://github.com/dona/repo/tree/HEAD/skills/deploy';
  fakeBackend({
    'GET /api/skill-sources': () => [],
    'GET /api/github/skills': ({ url: asked }) => {
      expect(asked.searchParams.get('query')).toBe('publicar');
      return [{ repository: 'dona/repo', path: 'skills/deploy', url }];
    },
  });
  const opened: string[] = [];
  renderAt(<SkillSources onOpen={(chosen) => opened.push(chosen)} />);
  expect(await screen.findByText(/Com uma conta conectada/)).toBeVisible();
  expect(screen.queryByLabelText('Texto da Skill')).toBeNull();
  act(() => notifyGitHub(connected));
  await userEvent.type(screen.getByLabelText('Texto da Skill'), 'publicar{Enter}');
  await userEvent.click(await screen.findByRole('button', { name: 'Inspecionar skills/deploy' }));
  expect(opened).toEqual([url]);
});
