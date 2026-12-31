import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import { LibraryView } from '@/features/library/LibraryView';
import type { ComparedItem, EnvironmentItem } from '@/lib/api';
import { fakeBackend, fakeDesktop, preview, problem, project, renderAt } from '@/test-utils';
import { CompareProjects } from './CompareProjects';

const item = (extra: Partial<EnvironmentItem>): EnvironmentItem => ({
  id: 'SKILL:deploy',
  kind: 'SKILL',
  key: 'deploy',
  detail: null,
  problem: null,
  ...extra,
});
const hook = item({ id: 'h', kind: 'HOOK', key: 'Stop::abc', detail: 'echo fim' });
const rule = item({ id: 'p', kind: 'PERMISSION', key: 'deny:Read(.env)' });
const secret = item({ id: 's', kind: 'SETTING', key: 'env.X', problem: 'Pode ser um segredo.' });

const states: ComparedItem[] = [
  { ...item({}), state: 'NEW' },
  { ...hook, state: 'CONFLICT' },
  { ...rule, state: 'SAME' },
  { ...item({ id: 'e', key: 'outra' }), state: 'EXTRA' },
];

const sent = vi.fn();
let desktop: ReturnType<typeof fakeDesktop>['desktop'];

beforeEach(() => {
  desktop = fakeDesktop().desktop;
  sent.mockReset();
  fakeBackend({
    'GET /api/projects': () => [project('p1', 'C:\\app'), project('p2', 'C:\\site')],
    'GET /api/templates': () => [
      { id: 't1', name: 'Base', description: '', items: 2, updatedAt: '2026-12-31T00:00:00Z' },
    ],
    'GET /api/templates/t1': () => ({
      id: 't1',
      name: 'Base',
      description: 'Padrão',
      items: [item({}), hook],
    }),
    'POST /api/templates': ({ body }) => {
      sent(body);
      return { id: 't1' };
    },
    'POST /api/templates/t1/items/remove': ({ body }) => sent(body),
    'GET /api/templates/t1/compare': () => states,
    'POST /api/templates/t1/apply': ({ body }) => {
      sent(body);
      return preview({ title: 'Aplicar template Base' });
    },
    'GET /api/environment': () => [item({}), rule, secret],
    'GET /api/environment/compare': ({ url }) =>
      url.searchParams.get('from') === 'p2' ? states : [],
    'POST /api/environment/copy': ({ body }) => {
      sent(body);
      return problem(409, 'O projeto mudou.');
    },
    'POST /api/changes/c1/apply': () => ({ operationId: 'o1' }),
  });
});

const button = (name: string | RegExp) => screen.findByRole('button', { name });
const openTemplates = () => renderAt(<LibraryView />, { view: 'library', panel: 'templates' });

it('cria a partir de um projeto e explica o que fica de fora', async () => {
  openTemplates();
  await userEvent.click(await button('Novo'));
  await userEvent.type(screen.getByLabelText('Nome'), 'Meu');
  await screen.findByRole('option', { name: 'app' });
  await userEvent.selectOptions(screen.getByLabelText('Copiar de'), 'app');
  const blocked = await screen.findByRole('checkbox', { name: 'env.X' });
  expect(blocked).toBeDisabled();
  expect(blocked).toHaveAccessibleDescription('Pode ser um segredo.');
  await userEvent.click(screen.getByRole('checkbox', { name: 'Negar Read(.env)' }));
  await userEvent.click(await button('Criar'));
  await waitFor(() =>
    expect(sent).toHaveBeenCalledWith({
      name: 'Meu',
      description: '',
      projectId: 'p1',
      items: ['SKILL:deploy'],
    }),
  );
});

it('ao aplicar, mantém o que existe até o usuário marcar', async () => {
  openTemplates();
  await userEvent.click(await button('Aplicar'));
  await screen.findByRole('option', { name: 'site' });
  await userEvent.selectOptions(screen.getByLabelText('Projeto'), 'site');
  expect(await screen.findByRole('checkbox', { name: 'deploy' })).toBeChecked();
  const conflict = screen.getByRole('checkbox', { name: 'Stop' });
  expect(conflict).not.toBeChecked();
  expect(screen.getByRole('checkbox', { name: 'Negar Read(.env)' })).toBeDisabled();
  expect(screen.getByRole('checkbox', { name: 'outra' })).toBeDisabled();
  await userEvent.click(conflict);
  await userEvent.click(await button('Revisar alterações'));
  expect(sent).toHaveBeenCalledWith({
    projectId: 'p2',
    items: ['SKILL:deploy', 'h'],
    replace: ['h'],
  });
  // Cancelar a revisão devolve a mesma seleção.
  await userEvent.click(await button('Cancelar'));
  expect(screen.getByRole('checkbox', { name: 'Stop' })).toBeChecked();
  await userEvent.click(await button('Revisar alterações'));
  await userEvent.click(await button('Confirmar'));
  expect(await screen.findByText(/Template aplicado/)).toBeVisible();
});

it('tira itens e mostra por que a importação foi recusada', async () => {
  openTemplates();
  const hooks = await screen.findByRole('region', { name: 'Hooks' });
  expect(within(hooks).getByText('echo fim')).toBeVisible();
  await userEvent.click(within(hooks).getByRole('checkbox'));
  await userEvent.click(await button('Tirar do template'));
  await waitFor(() => expect(sent).toHaveBeenCalledWith({ items: ['h'] }));
  desktop.importTemplate.mockResolvedValue({ status: 'rejected', message: 'Não é um template.' });
  await userEvent.click(await button('Importar arquivo…'));
  expect(await screen.findByRole('alert')).toHaveTextContent('Não é um template.');
});

it('compara projetos nos dois sentidos e mostra o erro sem perder a tela', async () => {
  renderAt(<CompareProjects projectId="p1" />);
  await screen.findByRole('option', { name: 'site' });
  expect(screen.queryByRole('option', { name: 'app' })).not.toBeInTheDocument();
  await userEvent.selectOptions(screen.getByLabelText('Comparar com'), 'site');
  await userEvent.click(await button('Revisar alterações'));
  expect(sent).toHaveBeenCalledWith({
    from: 'p2',
    to: 'p1',
    items: ['SKILL:deploy'],
    replace: [],
  });
  expect(await screen.findByRole('alert')).toHaveTextContent('O projeto mudou.');
  await userEvent.selectOptions(screen.getByLabelText('Sentido'), 'take');
  expect(await screen.findByText('Não há itens para comparar.')).toBeVisible();
});
