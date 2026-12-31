import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { Commit, GitStatus } from '@/lib/api';
import { fakeBackend, fakeDesktop, gitStatus } from '@/test-utils';
import { GitTab } from './GitTab';

const base = '/api/projects/p1/git';
const commit = (letter: string, subject: string): Commit => ({
  hash: letter.repeat(40),
  parents: ['0'.repeat(40)],
  author: 'Ana',
  email: 'ana@example.com',
  date: '2026-12-31T12:00:00Z',
  subject,
  body: '',
  files: [{ change: 'RENAMED', path: 'novo.txt', oldPath: 'velho.txt' }],
});

let status: GitStatus;
const file = vi.fn();
const compare = vi.fn();

beforeEach(() => {
  fakeDesktop();
  file.mockReset();
  compare.mockReset();
  status = gitStatus({
    changes: 2,
    upstream: 'origin/main',
    ahead: 1,
    files: [
      { kind: 'MODIFIED', path: 'a.txt', staged: true },
      { kind: 'UNTRACKED', path: 'b.txt', staged: false },
    ],
  });
  fakeBackend({
    [`GET ${base}`]: () => status,
    [`GET ${base}/overview`]: () => ({
      branches: [
        {
          name: 'main',
          remote: false,
          current: true,
          commit: 'a'.repeat(40),
          upstream: null,
          date: null,
        },
      ],
      remotes: [{ name: 'origin', url: 'https://github.com/dona/repo.git' }],
      unpushed: [commit('a', 'mais novo')],
    }),
    [`GET ${base}/log`]: () => [
      commit('a', 'mais novo'),
      commit('b', 'do meio'),
      commit('d', 'antigo'),
    ],
    [`GET ${base}/commit`]: () => commit('a', 'mais novo'),
    [`GET ${base}/compare`]: ({ url }) => {
      compare(url.searchParams.get('from'), url.searchParams.get('to'));
      return [];
    },
    'GET /api/projects/p1/history/compare': () => [
      { kind: 'SKILL', action: 'ADDED', name: 'deploy', details: [], files: [] },
    ],
    [`GET ${base}/file`]: ({ url }) => {
      file(Object.fromEntries(url.searchParams));
      return { before: 'um\n', after: 'dois\n', readable: true };
    },
  });
});

const click = async (name: string | RegExp) =>
  userEvent.click(await screen.findByRole('button', { name }));

it('mostra a sincronização e abre a diferença de um pendente', async () => {
  render(<GitTab projectId="p1" />);
  expect(await screen.findByText(/1 commit a enviar/)).toBeVisible();
  expect(screen.getByText(/O aplicativo não consulta a rede/)).toBeVisible();
  await click(/a\.txt.*modificado, preparado/);
  expect(await screen.findByText('dois')).toBeVisible();
  expect(file).toHaveBeenCalledWith({ from: status.commit, path: 'a.txt' });
  await click(/b\.txt/);
  await waitFor(() => expect(file).toHaveBeenLastCalledWith({ path: 'b.txt' }));
});

it('abre um commit e o arquivo renomeado', async () => {
  render(<GitTab projectId="p1" />);
  await click('Commits');
  expect(await screen.findByRole('button', { name: /mais novo.*não enviado/ })).toBeVisible();
  await click(/^mais novo/);
  await click(/novo\.txt.*renomeado de velho\.txt/);
  await waitFor(() =>
    expect(file).toHaveBeenCalledWith({
      from: '0'.repeat(40),
      to: 'a'.repeat(40),
      path: 'novo.txt',
      oldPath: 'velho.txt',
    }),
  );
});

it('compara sempre do mais antigo para o mais novo', async () => {
  render(<GitTab projectId="p1" />);
  await click('Commits');
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Comparar mais novo' }));
  await userEvent.click(screen.getByRole('checkbox', { name: 'Comparar antigo' }));
  expect(screen.getByRole('checkbox', { name: 'Comparar do meio' })).toBeDisabled();
  await click('Comparar os dois');
  expect(await screen.findByText(/são iguais neste projeto/)).toBeVisible();
  expect(await screen.findByText('Skill deploy adicionada')).toBeVisible();
  expect(compare).toHaveBeenCalledWith('d'.repeat(40), 'a'.repeat(40));
});

it('lista branches e remotos', async () => {
  render(<GitTab projectId="p1" />);
  await click('Branches e remotos');
  const remotes = await screen.findByRole('region', { name: 'Remotos' });
  expect(within(remotes).getByText('https://github.com/dona/repo.git')).toBeVisible();
  expect(screen.getByRole('button', { name: /main.*atual/ })).toBeVisible();
});

it('explica quando não dá para consultar', async () => {
  status = gitStatus({ state: 'REFUSED', message: 'O repositório aponta para um local de rede.' });
  render(<GitTab projectId="p1" />);
  expect(await screen.findByText(/local de rede/)).toBeVisible();
});
