import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { InstructionsDocument } from '@/lib/api';
import { fakeBackend, fakeDesktop, problem } from '@/test-utils';
import { setDraft } from '@/lib/drafts';
import { InstructionsView } from './InstructionsView';

const base = '/api/projects/p1/instructions';
let document: InstructionsDocument;
const save = vi.fn();
const restore = vi.fn();

beforeEach(() => {
  setDraft('p1:project', undefined);
  save.mockReset();
  restore.mockReset();
  fakeDesktop();
  document = {
    key: 'project',
    path: 'CLAUDE.md',
    exists: true,
    editable: true,
    reason: null,
    text: 'linha um\n',
    hash: 'h1',
  };
  save.mockImplementation(({ body }: { body: { text: string } }) => {
    document = { ...document, text: body.text, hash: 'h2' };
    return document;
  });
  fakeBackend({
    [`GET ${base}`]: () => [
      { key: 'project', path: 'CLAUDE.md', exists: true },
      { key: 'local', path: 'CLAUDE.local.md', exists: false },
    ],
    [`GET ${base}/project`]: () => document,
    [`PUT ${base}/project`]: (request) => save(request),
    [`GET ${base}/local`]: () => ({
      ...document,
      key: 'local',
      path: 'CLAUDE.local.md',
      exists: false,
      text: '',
      hash: null,
    }),
    [`GET ${base}/project/backups`]: () => [
      { id: 'b1', size: 10, createdAt: '2026-12-31T12:00:00Z' },
    ],
    [`GET ${base}/project/backups/b1`]: () => ({ text: 'versão antiga\n' }),
    [`POST ${base}/project/backups/b1/restore`]: (request) => {
      restore(request.body);
      document = { ...document, text: 'versão antiga\n', hash: 'h3' };
      return document;
    },
  });
});

const editor = () => screen.findByRole('textbox', { name: 'Conteúdo de CLAUDE.md' });
const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }));

it('mostra as diferenças antes de salvar', async () => {
  render(<InstructionsView projectId="p1" />);
  await userEvent.type(await editor(), 'linha dois');
  await click('Revisar alterações');
  expect(save).not.toHaveBeenCalled();
  expect(screen.getByText('linha dois')).toBeVisible();

  await click('Salvar');
  expect(save.mock.calls[0]?.[0].body).toEqual({ text: 'linha um\nlinha dois', baseHash: 'h1' });
  expect(await screen.findByText(/Salvo\./)).toBeVisible();
  expect(await editor()).toHaveValue('linha um\nlinha dois');
});

it('em mudança externa preserva o texto e só salva sobre a versão comparada', async () => {
  render(<InstructionsView projectId="p1" />);
  await userEvent.type(await editor(), 'meu texto');
  await click('Revisar alterações');
  save.mockImplementationOnce(() => {
    document = { ...document, text: 'de outro programa\n', hash: 'h9' };
    return problem(409, 'O arquivo mudou fora do aplicativo.', 'CHANGED_OUTSIDE');
  });
  await click('Salvar');

  expect(await screen.findByText(/mudou no disco/)).toBeVisible();
  expect(await screen.findByText('de outro programa')).toBeVisible();
  expect(screen.getByText('meu texto')).toBeVisible();

  await click('Salvar');
  await waitFor(() => expect(save).toHaveBeenCalledTimes(2));
  expect(save.mock.calls[1]?.[0].body).toEqual({ text: 'linha um\nmeu texto', baseHash: 'h9' });
});

it('percebe a mudança externa ao voltar para a janela', async () => {
  render(<InstructionsView projectId="p1" />);
  await userEvent.type(await editor(), 'x');
  document = { ...document, text: 'outro\n', hash: 'h9' };
  act(() => void window.dispatchEvent(new Event('focus')));
  expect(await screen.findByText(/mudou no disco/)).toBeVisible();
  expect(await editor()).toHaveValue('linha um\nx');
  await click('Descartar');
  expect(await editor()).toHaveValue('outro\n');
});

it('guarda o rascunho ao trocar de arquivo e avisa ao fechar a janela', async () => {
  render(<InstructionsView projectId="p1" />);
  await userEvent.type(await editor(), 'rascunho');
  expect(window.onbeforeunload).not.toBeNull();
  await click('CLAUDE.local.md (não existe)');
  expect(await screen.findByText(/ainda não existe/)).toBeVisible();
  await click('CLAUDE.md');
  expect(await editor()).toHaveValue('linha um\nrascunho');
  await click('Descartar');
  expect(window.onbeforeunload).toBeNull();
});

it('compara e restaura uma versão anterior', async () => {
  render(<InstructionsView projectId="p1" />);
  await click('Histórico');
  expect(await screen.findByText('versão antiga')).toBeVisible();
  await click('Restaurar esta versão');
  expect(await editor()).toHaveValue('versão antiga\n');
  expect(restore).toHaveBeenCalledWith({ baseHash: 'h1' });
});

it('explica quando é somente leitura', async () => {
  document = { ...document, editable: false, reason: 'O arquivo não está em UTF-8.' };
  render(<InstructionsView projectId="p1" />);
  expect(await screen.findByText('O arquivo não está em UTF-8.')).toBeVisible();
  expect(await editor()).toHaveAttribute('readonly');
  expect(screen.queryByRole('button', { name: 'Revisar alterações' })).not.toBeInTheDocument();
});
