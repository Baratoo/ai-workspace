import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { PreparedImport } from '@/lib/api';
import type { OpenedImport } from '@/lib/desktop';
import { fakeBackend, fakeDesktop, problem, project, renderAt } from '@/test-utils';
import { ResourceImport } from './ResourceImport';

let candidates: OpenedImport['candidates'];
let prepared: PreparedImport;
let desktop: ReturnType<typeof fakeDesktop>['desktop'];
const prepare = vi.fn();
const apply = vi.fn();
const installed = vi.fn();
const opened = (extra: Partial<OpenedImport> = {}): OpenedImport => ({
  id: 's1',
  kind: 'SKILL',
  repository: 'dona/repo',
  commit: '0123456789abcdef',
  details: null,
  candidates,
  ...extra,
});

beforeEach(() => {
  desktop = fakeDesktop().desktop;
  prepare.mockReset();
  apply.mockReset().mockReturnValue({ operationId: 'o1' });
  installed.mockReset();
  candidates = [{ path: 'skills/deploy', name: 'deploy' }];
  prepared = {
    name: 'deploy',
    description: 'Publica',
    files: [{ path: 'SKILL.md', size: 5, readable: true }],
    findings: [{ level: 'ATTENTION', code: 'HOOKS', title: 'Hooks', items: ['Stop: x.sh'] }],
    exists: false,
    blocked: false,
    warnings: [],
    widens: false,
    reason: null,
    changeId: 'c1',
    fingerprint: 'fp',
  };
  fakeBackend({
    'GET /api/projects': () => [project('p1', 'E:\\app'), project('p2', 'E:\\outro')],
    'GET /api/personal-config': () => ({ allowed: true, writable: true, path: '' }),
    'POST /api/imports': ({ body }) =>
      (body as { url: string }).url.includes('privado')
        ? problem(404, 'Repositório ou branch não encontrado.')
        : opened(),
    'POST /api/imports/s1/prepare': ({ body }) => prepare(body) ?? prepared,
    'GET /api/imports/s1/file': () => ({ text: 'texto da skill', hash: null, problem: null }),
    'POST /api/changes/c1/apply': ({ body }) => apply(body),
  });
});

const click = async (name: string | RegExp) =>
  userEvent.click(await screen.findByRole('button', { name }));

async function inspect(url = 'https://github.com/dona/repo') {
  renderAt(
    <ResourceImport
      kind="SKILL"
      target={{ scope: 'PROJECT', projectId: 'p1' }}
      onClose={() => undefined}
      onInstalled={installed}
    />,
  );
  await userEvent.type(screen.getByRole('textbox', { name: 'Endereço no GitHub' }), url);
  await click('Inspecionar');
}

it('mostra a inspeção e só instala o que foi mostrado', async () => {
  await inspect();
  expect(await screen.findByText('Stop: x.sh')).toBeVisible();
  expect(await screen.findByText('texto da skill')).toBeVisible();
  expect(apply).not.toHaveBeenCalled();
  await click('Instalar');
  await waitFor(() => expect(apply).toHaveBeenCalledWith({ fingerprint: 'fp' }));
  expect(installed).toHaveBeenCalledWith({
    kind: 'SKILL',
    scope: 'PROJECT',
    projectId: 'p1',
    path: 'deploy',
  });
});

it('trocar o destino inspeciona de novo para ele', async () => {
  await inspect();
  await screen.findByText('Stop: x.sh');
  await userEvent.selectOptions(
    screen.getByRole('combobox', { name: 'Instalar em' }),
    'Pessoal, em todos os projetos',
  );
  await waitFor(() =>
    expect(prepare).toHaveBeenLastCalledWith({
      path: 'skills/deploy',
      scope: 'USER',
      projectId: null,
      replace: false,
    }),
  );
});

it('não instala quando está bloqueada ou já existe', async () => {
  prepared = {
    ...prepared,
    exists: true,
    blocked: true,
    changeId: null,
    findings: [{ level: 'BLOCKING', code: 'PLUGIN', title: 'É também um plugin', items: [] }],
  };
  await inspect();
  expect(await screen.findByText('É também um plugin')).toBeVisible();
  expect(screen.getByText(/Já existe deploy no destino/)).toBeVisible();
  expect(screen.getByRole('button', { name: 'Instalar' })).toBeDisabled();
});

it('exige um aceite próprio quando amplia permissões', async () => {
  prepared = { ...prepared, widens: true };
  await inspect();
  const consent = await screen.findByRole('checkbox', { name: /sem perguntar/ });
  expect(screen.getByRole('button', { name: 'Instalar' })).toBeDisabled();
  await userEvent.click(consent);
  expect(screen.getByRole('button', { name: 'Instalar' })).toBeEnabled();
});

it('pede para escolher quando há várias e volta à lista', async () => {
  candidates = [...candidates, { path: 'skills/outra', name: 'outra' }];
  await inspect();
  await click(/^deploy/);
  expect(await screen.findByRole('button', { name: 'Instalar' })).toBeEnabled();
  await click('Voltar');
  expect(await screen.findByRole('button', { name: /^outra/ })).toBeVisible();
});

it('explica a falha e mantém o endereço digitado', async () => {
  await inspect('https://github.com/dona/privado');
  expect(await screen.findByRole('alert')).toHaveTextContent('Repositório ou branch');
  expect(screen.getByRole('textbox')).toHaveValue('https://github.com/dona/privado');
});

it('importa de uma pasta local', async () => {
  desktop.openLocalImport.mockResolvedValueOnce({
    status: 'done',
    value: opened({ repository: null, commit: null, candidates: [{ path: '', name: 'deploy' }] }),
  });
  renderAt(<ResourceImport kind="SKILL" onClose={() => undefined} onInstalled={installed} />);
  await click(/Escolher pasta/);
  // Sem destino escolhido nada é preparado.
  expect(await screen.findByRole('button', { name: 'Instalar' })).toBeDisabled();
  expect(prepare).not.toHaveBeenCalled();
});
