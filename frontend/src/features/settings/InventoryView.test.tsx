import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it } from 'vitest';
import type { Inventory, InventoryItem } from '@/lib/api';
import { fakeBackend, fakeDesktop } from '@/test-utils';
import { InventoryView } from './InventoryView';

const item = (extra: Partial<InventoryItem>): InventoryItem => ({
  kind: 'SETTING',
  name: 'model',
  scope: 'PROJECT',
  file: '.claude/settings.json',
  status: 'ACTIVE',
  values: ['sonnet'],
  note: null,
  ...extra,
});

let inventory: Inventory;
let desktop: ReturnType<typeof fakeDesktop>['desktop'];

beforeEach(() => {
  desktop = fakeDesktop().desktop;
  inventory = {
    personalIncluded: true,
    problems: [],
    items: [
      item({}),
      item({
        scope: 'USER',
        file: '~/.claude/settings.json',
        status: 'OVERRIDDEN',
        note: 'Substituído por: projeto',
      }),
      item({ kind: 'SKILL', name: 'deploy', values: ['Publica o sistema'] }),
    ],
  };
  fakeBackend({ 'GET /api/projects/p1/inventory': () => inventory });
});

it('mostra o que vale, de onde vem e por que o resto não vale', async () => {
  render(<InventoryView projectId="p1" />);
  const settings = await screen.findByRole('region', { name: 'Ajustes' });
  const [winner, loser] = within(settings).getAllByRole('listitem');
  expect(winner).toHaveTextContent('Projeto');
  expect(winner).toHaveTextContent('Em vigor');
  expect(loser).toHaveTextContent('Pessoal');
  expect(loser).toHaveTextContent('Substituído por: projeto');
});

it('filtra por nome ou valor', async () => {
  render(<InventoryView projectId="p1" />);
  const filter = await screen.findByRole('searchbox');
  await userEvent.type(filter, 'publica');
  expect(await screen.findByText('deploy')).toBeVisible();
  expect(screen.queryByRole('region', { name: 'Ajustes' })).not.toBeInTheDocument();
  await userEvent.type(filter, 'xyz');
  expect(await screen.findByText('Nada corresponde ao filtro.')).toBeVisible();
});

it('avisa que está incompleto e inclui a configuração pessoal', async () => {
  inventory = { ...inventory, personalIncluded: false };
  render(<InventoryView projectId="p1" />);
  expect(await screen.findByText(/pode ser diferente/)).toBeVisible();
  inventory = { ...inventory, personalIncluded: true };
  await userEvent.click(screen.getByRole('button', { name: 'Incluir…' }));
  expect(desktop.allowPersonalConfig).toHaveBeenCalledOnce();
  await expect.poll(() => screen.queryByText(/pode ser diferente/)).toBeNull();
});

it('lista arquivos que não puderam ser lidos', async () => {
  inventory = {
    ...inventory,
    items: [],
    problems: [{ file: '.mcp.json', message: 'JSON inválido na linha 3.' }],
  };
  render(<InventoryView projectId="p1" />);
  expect(await screen.findByText(/JSON inválido na linha 3/)).toBeVisible();
  expect(screen.getByText('Nenhuma configuração do Claude Code encontrada.')).toBeVisible();
});
