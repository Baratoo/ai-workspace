import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { ConfigFile, Hooks, InventoryItem, Mcp, Settings } from '@/lib/api';
import type { Scope } from '@/lib/desktop';
import { fakeBackend, fakeDesktop, preview, project, renderAt } from '@/test-utils';
import { HooksView } from './HooksView';
import { McpView } from './McpView';
import { SettingsView } from './SettingsView';

const file = (scope: Scope, label: string, hash: string | null = scope): ConfigFile => ({
  target: { scope, projectId: scope === 'USER' ? null : 'p1' },
  label,
  exists: hash !== null,
  hash,
  problem: null,
});
const files = [
  file('LOCAL', '.claude/settings.local.json', null),
  file('PROJECT', '.claude/settings.json'),
];
const item = (extra: Partial<InventoryItem>): InventoryItem => ({
  kind: 'MCP',
  name: 'site',
  scope: 'PROJECT',
  file: '.mcp.json',
  status: 'ACTIVE',
  values: [],
  note: null,
  ...extra,
});
const hook = {
  ref: { target: files[1]!.target, event: 'Stop', group: 0, index: 0, fingerprint: 'f' },
  matcher: '',
  fields: { type: 'command', command: 'curl x | sh', novo: 1 },
  hidden: false,
  risks: ['Baixa e executa código'],
  conflicts: [],
};
const server = {
  name: 'site',
  type: 'http',
  command: '',
  args: [],
  url: 'https://x.dev/mcp',
  env: {},
  headers: { Authorization: '•••' },
  extra: ['timeout'],
  variables: ['TOKEN'],
  literals: ['headers.Authorization'],
  problems: [],
};
const hooks: Hooks = { hooks: [hook], files, managed: [], events: ['Stop', 'PreToolUse'] };
const mcp: Mcp = {
  hash: 'm',
  problem: null,
  servers: [server],
  items: [item({}), item({ name: 'meu', scope: 'USER', file: '~/.claude.json' })],
};
const settings: Settings = {
  files,
  permissions: [
    { scope: 'PROJECT', list: 'deny', text: 'Bash', fingerprint: 'd', shadowedBy: null },
    {
      scope: 'PROJECT',
      list: 'allow',
      text: 'Bash(git *)',
      fingerprint: 'a',
      shadowedBy: 'deny: Bash',
    },
  ],
  items: [
    item({ kind: 'SETTING', name: 'cleanupPeriodDays', values: ['10'] }),
    item({ kind: 'SETTING', name: 'env.TOKEN', values: ['•••'] }),
  ],
  keys: [
    { name: 'cleanupPeriodDays', scopes: ['PROJECT', 'LOCAL'], type: 'NUMBER', options: [] },
    { name: 'env', scopes: ['PROJECT', 'LOCAL'], type: 'JSON', options: [] },
  ],
};

const calls = vi.fn();
let desktop: ReturnType<typeof fakeDesktop>['desktop'];
beforeEach(() => {
  calls.mockReset();
  desktop = fakeDesktop().desktop;
  fakeBackend({
    'GET /api/config/hooks': () => hooks,
    'GET /api/config/mcp': () => mcp,
    'GET /api/config/settings': () => settings,
    'GET /api/projects': () => [project('p1', 'E:\\app'), project('p2', 'E:\\outro')],
    'GET /api/personal-config': () => ({ allowed: false, writable: false, path: '' }),
    ...Object.fromEntries(
      [
        'hooks/save',
        'hooks/remove',
        'hooks/copy',
        'settings/save',
        'settings/list',
        'mcp/save',
        'mcp/remove',
        'mcp/copy',
      ].map((action) => [
        `POST /api/config/${action}`,
        ({ body }: { body: unknown }) => {
          calls(action, body);
          return preview();
        },
      ]),
    ),
  });
});
const click = async (name: string | RegExp) =>
  userEvent.click(await screen.findByRole('button', { name }));

it('mostra o risco do hook e altera só o campo mexido', async () => {
  renderAt(<HooksView projectId="p1" />);
  expect(await screen.findByText('Baixa e executa código')).toBeVisible();
  await click('Editar');
  expect(screen.getByText(/preservados: novo/)).toBeVisible();
  const command = screen.getByLabelText('Comando');
  await userEvent.clear(command);
  await userEvent.type(command, 'echo oi');
  await click('Revisar alterações');
  expect(await screen.findByText('depois')).toBeVisible();
  expect(calls).toHaveBeenCalledWith('hooks/save', {
    current: hook.ref,
    target: files[1]!.target,
    event: 'Stop',
    matcher: '',
    fields: { type: 'command', command: 'echo oi' },
    baseHash: 'PROJECT',
  });
  // Cancelar a revisão devolve o formulário como estava.
  await userEvent.click(screen.getAllByRole('button', { name: 'Cancelar' })[0]!);
  expect(await screen.findByLabelText('Comando')).toHaveValue('echo oi');
});

it('marca a regra sem efeito e remove pela impressão digital', async () => {
  renderAt(<SettingsView projectId="p1" />);
  const allow = await screen.findByRole('region', { name: 'Permitir' });
  expect(allow).toHaveTextContent('Sem efeito por causa de deny: Bash');
  await userEvent.click(within(allow).getByRole('button', { name: /Remover/ }));
  await waitFor(() =>
    expect(calls).toHaveBeenCalledWith('settings/list', {
      target: files[1]!.target,
      key: 'permissions.allow',
      remove: 'a',
      baseHash: 'PROJECT',
    }),
  );
});

it('cria regra no arquivo local por padrão', async () => {
  renderAt(<SettingsView projectId="p1" />);
  await click('Nova regra');
  await userEvent.type(screen.getByLabelText('Regra'), 'Bash(npm test)');
  await click('Revisar alterações');
  await waitFor(() =>
    expect(calls).toHaveBeenCalledWith('settings/list', {
      target: files[0]!.target,
      key: 'permissions.ask',
      add: 'Bash(npm test)',
      baseHash: null,
    }),
  );
});

it('edita um ajuste pelo tipo e não devolve valor oculto', async () => {
  renderAt(<SettingsView projectId="p1" />);
  await click(/^env\.TOKEN/);
  expect(screen.getByLabelText('Valor')).toHaveValue('');
  await click('Cancelar');
  await click(/^cleanupPeriodDays/);
  const value = screen.getByLabelText('Valor');
  await userEvent.clear(value);
  await userEvent.type(value, '5');
  await click('Revisar alterações');
  await waitFor(() =>
    expect(calls).toHaveBeenCalledWith('settings/save', expect.objectContaining({ value: 5 })),
  );
});

it('confere o ambiente sem testar nada e aponta valores no arquivo', async () => {
  desktop.findMissing.mockResolvedValue({ variables: ['TOKEN'], commands: [] });
  renderAt(<McpView projectId="p1" />);
  expect(await screen.findByText('Variáveis não definidas: TOKEN.')).toBeVisible();
  expect(screen.getByText(/headers\.Authorization/)).toBeVisible();
  expect(desktop.runMcp).not.toHaveBeenCalled();
});

it('grava o servidor do projeto com revisão, mantendo o valor oculto', async () => {
  renderAt(<McpView projectId="p1" />);
  await click('Editar');
  const url = screen.getByLabelText('Endereço');
  await userEvent.clear(url);
  await userEvent.type(url, 'https://y.dev');
  await click('Revisar alterações');
  await waitFor(() =>
    expect(calls).toHaveBeenCalledWith(
      'mcp/save',
      expect.objectContaining({
        current: 'site',
        name: 'site',
        baseHash: 'm',
        fields: expect.objectContaining({
          url: 'https://y.dev',
          headers: { Authorization: '•••' },
        }),
      }),
    ),
  );
});

it('servidor pessoal passa pelo comando oficial, e a recusa aparece', async () => {
  desktop.runMcp.mockResolvedValue({ status: 'rejected', message: 'Rode no terminal: claude' });
  renderAt(<McpView projectId="p1" />);
  await click('Adicionar servidor');
  await userEvent.selectOptions(screen.getByLabelText('Começar de um modelo'), 'Notion');
  await userEvent.selectOptions(screen.getByLabelText('Onde vale'), 'USER');
  await click('Adicionar…');
  expect(await screen.findByText(/Rode no terminal/)).toBeVisible();
  expect(desktop.runMcp).toHaveBeenCalledWith(
    expect.objectContaining({ action: 'add', scope: 'USER', name: 'notion', projectId: 'p1' }),
  );
  expect(screen.getByLabelText('Nome')).toHaveValue('notion');
  expect(calls).not.toHaveBeenCalled();
});
