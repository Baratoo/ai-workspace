import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { ResourceItem } from '@/lib/api';
import { fakeBackend, fakeDesktop, renderAt } from '@/test-utils';
import { LibraryView } from './LibraryView';

const item = (extra: Partial<ResourceItem>): ResourceItem => ({
  kind: 'SKILL',
  scope: 'PROJECT',
  projectId: 'p1',
  projectName: 'app',
  path: 'deploy',
  name: 'deploy',
  description: 'Publica',
  fingerprint: 'a',
  labels: ['Entrega'],
  imported: false,
  ...extra,
});

let sources: string[];
const labels = vi.fn();

beforeEach(() => {
  fakeDesktop();
  labels.mockReset();
  sources = [];
  fakeBackend({
    'GET /api/resources': () => [
      item({}),
      item({ scope: 'USER', projectId: null, projectName: null, fingerprint: 'b' }),
      item({ path: 'testes', name: 'testes', description: 'Roda tudo', labels: [] }),
    ],
    'GET /api/resources/details': () => ({
      name: 'deploy',
      description: null,
      files: [],
      complete: true,
      findings: [],
      origin: null,
    }),
    'PUT /api/resources/labels': ({ body }) => labels(body),
    'GET /api/skill-sources': () => sources,
    'POST /api/skill-sources': () => {
      sources = ['dona/repo'];
    },
    'GET /api/skill-sources/search': () => [
      {
        fullName: 'dona/repo',
        description: 'Coleção',
        license: null,
        stars: 1234,
        pushedAt: '2026-12-01T00:00:00Z',
        archived: false,
        url: 'https://github.com/dona/repo',
      },
    ],
  });
});

it('junta as cópias e mostra que as versões são diferentes', async () => {
  renderAt(<LibraryView />, { view: 'library' });
  const list = await screen.findByRole('region', { name: 'Skills' });
  expect(await within(list).findByRole('button', { name: /deploy.*pessoal e app/ })).toBeVisible();
  const used = await screen.findByRole('list', { name: 'Onde é usada' });
  expect(within(used).getAllByRole('listitem')).toHaveLength(2);
  expect(await screen.findByRole('heading', { name: 'app' })).toBeVisible();
  expect(await screen.findByText('Há 2 versões diferentes entre os projetos.')).toBeVisible();
});

it('filtra por texto e por categoria', async () => {
  renderAt(<LibraryView />, { view: 'library' });
  await userEvent.type(await screen.findByRole('searchbox'), 'roda');
  expect(screen.queryByRole('button', { name: /^deploy/ })).not.toBeInTheDocument();
  await userEvent.clear(screen.getByRole('searchbox'));
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Categoria' }), 'Entrega');
  expect(screen.queryByRole('button', { name: /^testes/ })).not.toBeInTheDocument();
});

it('salva categorias', async () => {
  renderAt(<LibraryView />, { view: 'library' });
  await userEvent.click(await screen.findByRole('button', { name: 'Entrega' }));
  const field = screen.getByRole('textbox', { name: /Categorias/ });
  await userEvent.type(field, ', Git{Enter}');
  await waitFor(() =>
    expect(labels).toHaveBeenCalledWith({
      kind: 'SKILL',
      name: 'deploy',
      labels: ['Entrega', 'Git'],
    }),
  );
});

it('procura repositórios, mostra a licença e guarda', async () => {
  renderAt(<LibraryView />, { view: 'library' });
  await userEvent.click(await screen.findByRole('button', { name: 'Procurar no GitHub' }));
  await userEvent.type(
    await screen.findByRole('searchbox', { name: 'Assunto da Skill' }),
    'x{Enter}',
  );
  expect(await screen.findByText(/licença não identificada, 1\.234 estrelas/)).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Guardar' }));
  expect(await screen.findByRole('button', { name: 'Esquecer dona/repo' })).toBeVisible();
});
