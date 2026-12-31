import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { Timeline, TimelineEntry } from '@/lib/api';
import { fakeBackend, fakeDesktop, preview } from '@/test-utils';
import { TimelineList } from './TimelineList';

const entry = (extra: Partial<TimelineEntry>): TimelineEntry => ({
  type: 'COMMIT',
  projectId: 'p1',
  projectName: 'erp',
  at: '2026-12-31T12:00:00Z',
  title: 'ajusta hooks',
  author: 'Ana',
  commit: 'a'.repeat(40),
  operationId: null,
  undone: false,
  localId: null,
  changes: [
    { kind: 'HOOK', action: 'ADDED', name: 'PreToolUse', details: ['node x.mjs'], files: [] },
    { kind: 'SKILL', action: 'REMOVED', name: 'deploy', details: [], files: [] },
  ],
  ...extra,
});

let pages: Timeline[];
const calls = vi.fn();
const openCommit = vi.fn();

beforeEach(() => {
  fakeDesktop();
  calls.mockReset();
  openCommit.mockReset();
  pages = [
    {
      entries: [
        entry({}),
        entry({
          type: 'OPERATION',
          title: 'Alterar Skill x',
          commit: null,
          operationId: 'o1',
          at: '2026-12-31T11:00:00Z',
        }),
      ],
      more: true,
      problems: ['outro: O repositório aponta para um local de rede.'],
    },
    {
      entries: [
        entry({
          type: 'OPERATION',
          title: 'Alterar Skill x',
          commit: null,
          operationId: 'o1',
          at: '2026-12-31T11:00:00Z',
        }),
        entry({
          type: 'LOCAL',
          title: null,
          commit: null,
          localId: 7,
          projectId: null,
          projectName: null,
          at: '2026-12-30T11:00:00Z',
          changes: [
            { kind: 'SETTING', action: 'MODIFIED', name: 'model', details: ['a → b'], files: [] },
          ],
        }),
      ],
      more: false,
      problems: [],
    },
  ];
  fakeBackend({
    'GET /api/timeline': ({ url }) => {
      calls(Object.fromEntries(url.searchParams));
      return pages[url.searchParams.has('before') ? 1 : 0];
    },
    'GET /api/timeline/local/7': () => ({ before: 'um\n', after: 'dois\n', readable: true }),
    'POST /api/operations/o1/undo': () => preview({ title: 'Desfazer: Alterar Skill x' }),
  });
});

const click = async (name: string | RegExp, index = 0) =>
  userEvent.click((await screen.findAllByRole('button', { name }))[index]!);

it('descreve o que mudou no Claude Code e mostra projetos com problema', async () => {
  render(<TimelineList onOpenCommit={openCommit} />);
  expect(await screen.findByText(/Hook adicionado em PreToolUse/)).toHaveTextContent('node x.mjs');
  expect(screen.getByText('Skill deploy removida')).toBeVisible();
  expect(screen.getByText(/outro: O repositório aponta/)).toBeVisible();
  await click('Ver commit');
  expect(openCommit).toHaveBeenCalledWith('p1', 'a'.repeat(40));
});

it('carrega mais sem repetir e explica a data das mudanças locais', async () => {
  render(<TimelineList onOpenCommit={openCommit} />);
  await click('Mostrar mais');
  expect(await screen.findByText('Ajuste model alterado')).toBeVisible();
  expect(screen.getAllByText('Alterar Skill x')).toHaveLength(1);
  expect(screen.getByText(/data em que foi percebida/)).toHaveTextContent('Pessoal');
  await click('Diferenças', 1);
  expect(await screen.findByText('dois')).toBeVisible();
});

it('filtra por tipo e período', async () => {
  render(<TimelineList projectId="p1" onOpenCommit={openCommit} />);
  await userEvent.selectOptions(
    await screen.findByRole('combobox', { name: 'Tipo de alteração' }),
    'Hook',
  );
  await userEvent.selectOptions(
    screen.getByRole('combobox', { name: 'Período' }),
    'Todo o período',
  );
  await waitFor(() => expect(calls).toHaveBeenLastCalledWith({ projectId: 'p1', kinds: 'HOOK' }));
  expect(screen.getByRole('checkbox', { name: 'Incluir commits de código' })).toBeDisabled();
});

it('desfazer passa pela revisão', async () => {
  render(<TimelineList onOpenCommit={openCommit} />);
  await click('Desfazer…');
  expect(await screen.findByRole('heading', { name: 'Desfazer: Alterar Skill x' })).toBeVisible();
  expect(screen.getByRole('button', { name: 'Confirmar' })).toBeEnabled();
});
