import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it } from 'vitest';
import { directory, fakeBackend, fakeDesktop, project } from '@/test-utils';
import { DirectoriesView } from './DirectoriesView';

let directories = [directory('d1', 'E:\\Projetos')];

beforeEach(() => {
  directories = [directory('d1', 'E:\\Projetos')];
  fakeDesktop();
  fakeBackend({
    'GET /api/authorized-directories': () => directories,
    'GET /api/personal-config': () => ({ allowed: false, path: 'C:\\Users\\x\\.claude' }),
    'GET /api/projects': () => [project('p1', 'E:\\Projetos\\erp')],
    'GET /api/authorized-directories/d1/candidates': () => ({ candidates: [], partial: false }),
    'DELETE /api/authorized-directories/d1': () => {
      directories = [];
    },
  });
});

it('avisa quais projetos saem junto ao remover o acesso', async () => {
  render(<DirectoriesView />);
  expect(await screen.findByText('erp')).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Remover acesso' }));
  expect(screen.getByText(/1 projeto sai da lista/)).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Remover' }));
  expect(await screen.findByText('Nenhuma pasta autorizada')).toBeVisible();
});

it('procura projetos em uma pasta já autorizada', async () => {
  render(<DirectoriesView />);
  await userEvent.click(await screen.findByRole('button', { name: 'Procurar projetos' }));
  expect(await screen.findByText('Nenhum projeto encontrado')).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Fechar' }));
  expect(screen.getByText('Projetos desta pasta')).toBeVisible();
});
