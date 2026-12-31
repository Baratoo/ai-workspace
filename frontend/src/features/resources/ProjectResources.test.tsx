import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { Inventory, InventoryItem, ResourceDetails } from '@/lib/api';
import { setDraft } from '@/lib/drafts';
import { fakeBackend, fakeDesktop, preview, problem, project, renderAt } from '@/test-utils';
import { ProjectResources } from './ProjectResources';

const text = '---\ndescription: Publica\nfuturo: 1\n---\ncorpo\n';
const item = (extra: Partial<InventoryItem>): InventoryItem => ({
  kind: 'SKILL',
  name: 'deploy',
  scope: 'PROJECT',
  file: '.claude/skills/deploy/SKILL.md',
  status: 'ACTIVE',
  values: ['Publica o sistema'],
  note: null,
  ...extra,
});

let inventory: Inventory;
let details: ResourceDetails;
const calls = vi.fn();
const routes = () => ({
  'GET /api/projects/p1/inventory': () => inventory,
  'GET /api/projects/p1/skills/removed': () => [],
  'GET /api/projects': () => [project('p1', 'E:\\app'), project('p2', 'E:\\outro')],
  'GET /api/personal-config': () => ({ allowed: true, writable: false, path: '' }),
  'GET /api/resources/details': () => details,
  'GET /api/resources/file': ({ url }: { url: URL }) => ({
    text: url.searchParams.get('file') === 'SKILL.md' ? text : '<img src=x onerror=alert(1)>',
    hash: 'h1',
    problem: null,
  }),
  'POST /api/resources/header': ({ body }: { body: unknown }) => {
    const { text: current, changes } = body as { text: string; changes: Record<string, string> };
    const description = changes['description'];
    return {
      text: description ? current.replace('Publica', description) : current,
      fields: { description: description ?? 'Publica', futuro: 1 },
      valid: true,
    };
  },
  ...Object.fromEntries(
    ['create', 'save', 'copy', 'remove', 'restore', 'update'].map((action) => [
      `POST /api/resources/${action}`,
      ({ body }: { body: unknown }) => calls(action, body) ?? preview(),
    ]),
  ),
  'POST /api/changes/c1/apply': ({ body }: { body: unknown }) =>
    calls('apply', body) ?? { operationId: 'o1' },
});

beforeEach(() => {
  calls.mockReset();
  setDraft('SKILL:PROJECT:p1:deploy:SKILL.md', undefined);
  fakeDesktop();
  inventory = {
    personalIncluded: true,
    problems: [],
    items: [
      item({ status: 'OVERRIDDEN', note: 'Substituído por: pessoal' }),
      item({ scope: 'USER', file: '~/.claude/skills/deploy/SKILL.md' }),
      item({ kind: 'COMMAND', name: 'front:tela', file: '.claude/commands/front/tela.md' }),
      item({ kind: 'AGENT', name: 'outro' }),
    ],
  };
  details = {
    name: 'deploy',
    description: 'Publica o sistema',
    files: [
      { path: 'SKILL.md', size: 10, readable: true },
      { path: 'run.sh', size: 10, readable: true },
      { path: 'atalho', size: null, readable: false },
    ],
    complete: true,
    findings: [{ level: 'ATTENTION', code: 'SCRIPTS', title: 'Scripts', items: ['run.sh'] }],
    origin: null,
  };
  fakeBackend(routes());
});

const open = async () => {
  renderAt(<ProjectResources projectId="p1" kind="SKILL" />, {
    view: 'projects',
    projectId: 'p1',
    tab: 'claude',
    section: 'SKILL',
  });
  await userEvent.click((await screen.findAllByRole('button', { name: /^deploy/ }))[0]!);
  await screen.findByRole('heading', { name: 'deploy' });
};
const click = async (name: string | RegExp) =>
  userEvent.click(await screen.findByRole('button', { name }));

it('mostra qual vale quando o nome se repete, e os comandos antigos', async () => {
  renderAt(<ProjectResources projectId="p1" kind="SKILL" />, { view: 'projects' });
  const rows = await screen.findAllByRole('listitem');
  expect(rows).toHaveLength(3);
  expect(rows[0]).toHaveTextContent('Substituído por: pessoal');
  expect(rows[1]).toHaveTextContent('Em vigor');
  expect(rows[2]).toHaveTextContent('comando');
});

it('mostra os arquivos sempre como texto', async () => {
  await open();
  await click(/^run\.sh/);
  expect(await screen.findByText('<img src=x onerror=alert(1)>')).toBeVisible();
  expect(document.querySelector('img')).toBeNull();
  expect(screen.getByRole('button', { name: /atalho/ })).toBeDisabled();
});

it('edita um campo, revisa a diferença e só então grava', async () => {
  await open();
  await click('Editar');
  const field = await screen.findByRole('textbox', { name: 'Descrição (obrigatório)' });
  expect(screen.getByText(/preservados e editáveis pelo texto: futuro/)).toBeVisible();
  await userEvent.clear(field);
  await userEvent.type(field, 'Entrega');
  await userEvent.tab();
  await waitFor(() =>
    expect(screen.getByRole('button', { name: 'Revisar alterações' })).toBeEnabled(),
  );
  await click('Revisar alterações');

  expect(await screen.findByText('depois')).toBeVisible();
  expect(calls).toHaveBeenCalledWith('save', {
    ref: { kind: 'SKILL', scope: 'PROJECT', projectId: 'p1', path: 'deploy' },
    file: 'SKILL.md',
    text: text.replace('Publica', 'Entrega'),
    baseHash: 'h1',
  });
  expect(calls).not.toHaveBeenCalledWith('apply', expect.anything());
  await click('Confirmar');
  await waitFor(() => expect(calls).toHaveBeenCalledWith('apply', { fingerprint: 'fp' }));
});

it('revisar logo após digitar espera o campo ser aplicado, sem perder nenhuma edição', async () => {
  const slow = routes();
  const header = slow['POST /api/resources/header'];
  let current: Record<string, unknown> = { description: 'Publica', futuro: 1 };
  fakeBackend({
    ...slow,
    'POST /api/resources/header': async (request: { body: unknown }) => {
      const { text: sent, changes } = request.body as {
        text: string;
        changes: Record<string, string>;
      };
      if (Object.keys(changes).length === 0) return header(request);
      await new Promise((resolve) => setTimeout(resolve, 60));
      current = { ...current, ...changes };
      const [key, value] = Object.entries(changes)[0]!;
      return {
        text: sent.replace('corpo', `${key}=${value}\ncorpo`),
        fields: current,
        valid: true,
      };
    },
  });
  await open();
  await userEvent.click(await screen.findByRole('button', { name: 'Editar' }));
  await userEvent.type(await screen.findByLabelText('Descrição (obrigatório)'), ' rápido');
  await userEvent.type(screen.getByLabelText('Quando usar'), 'sempre');
  await userEvent.click(screen.getByRole('button', { name: 'Revisar alterações' }));
  await waitFor(() => expect(calls).toHaveBeenCalled());
  const [, body] = calls.mock.calls[0] as [string, { text: string }];
  expect(body.text).toContain('description=Publica rápido');
  expect(body.text).toContain('when_to_use=sempre');
});

it('cancelar a revisão não perde o texto', async () => {
  await open();
  await click('Editar');
  await click('Texto');
  const editor = await screen.findByRole('textbox', { name: 'Conteúdo do arquivo' });
  await userEvent.type(editor, 'mais');
  await click('Revisar alterações');
  await click('Cancelar');
  expect(await screen.findByRole('textbox', { name: 'Conteúdo do arquivo' })).toHaveValue(
    `${text}mais`,
  );
});

it('mudança que amplia permissões exige um aceite próprio', async () => {
  calls.mockImplementation((action) =>
    action === 'remove' ? preview({ widens: true, warnings: ['Cuidado.'] }) : undefined,
  );
  await open();
  await click('Remover…');
  expect(await screen.findByText('Cuidado.')).toBeVisible();
  expect(screen.getByRole('button', { name: 'Confirmar' })).toBeDisabled();
  await userEvent.click(screen.getByRole('checkbox'));
  expect(screen.getByRole('button', { name: 'Confirmar' })).toBeEnabled();
});

it('copia para outro projeto e explica quando já existe', async () => {
  calls.mockImplementation((action) =>
    action === 'copy' ? problem(409, 'O destino já tem este Skill.', 'RESOURCE_EXISTS') : undefined,
  );
  await open();
  await click('Copiar para…');
  const target = await screen.findByRole('combobox', { name: 'Destino' });
  await waitFor(() => expect(within(target).getAllByRole('option')).toHaveLength(2));
  expect(within(target).queryByRole('option', { name: 'app' })).toBeNull();
  await userEvent.selectOptions(target, 'outro');
  await click('Revisar cópia');
  expect(await screen.findByRole('alert')).toHaveTextContent('já tem este Skill');
  expect(calls).toHaveBeenCalledWith(
    'copy',
    expect.objectContaining({ scope: 'PROJECT', projectId: 'p2', replace: false }),
  );
});

it('mostra a versão nova da origem e o que foi alterado aqui', async () => {
  details = {
    ...details,
    origin: {
      url: 'https://github.com/dona/repo/tree/abc',
      commit: 'abc',
      installedAt: '2026-12-31T12:00:00Z',
      modified: true,
    },
  };
  fakeBackend({
    ...routes(),
    'POST /api/resources/update-check': () => ({
      state: 'AVAILABLE',
      installedCommit: 'abc',
      remoteCommit: 'def',
      remoteChanges: ['novo.txt'],
      localChanges: ['SKILL.md'],
    }),
  });
  await open();
  await click('Procurar atualização');
  expect(await screen.findByText('Há uma versão nova.')).toBeVisible();
  expect(screen.getByText(/Você alterou/)).toHaveTextContent('SKILL.md');
  await click('Ver diferenças e atualizar');
  expect(await screen.findByRole('button', { name: 'Confirmar' })).toBeVisible();
});

it('cria a partir do modelo', async () => {
  renderAt(<ProjectResources projectId="p1" kind="SKILL" />, { view: 'projects' });
  await click('Nova Skill');
  await userEvent.type(await screen.findByRole('textbox', { name: 'Nome' }), 'minha');
  await click('Continuar');
  await click('Revisar alterações');
  expect(calls).toHaveBeenCalledWith('create', {
    ref: { kind: 'SKILL', scope: 'PROJECT', projectId: 'p1', path: 'minha' },
    text: expect.stringContaining('name: minha'),
  });
});
