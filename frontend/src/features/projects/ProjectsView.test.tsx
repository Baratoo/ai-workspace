import { act, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it } from 'vitest';
import type { GitStatus } from '@/lib/api';
import type { Project } from '@/lib/desktop';
import { directory, fakeBackend, fakeDesktop, problem, project, renderAt } from '@/test-utils';
import { ProjectsView } from './ProjectsView';

let projects: Project[];
let desktop: ReturnType<typeof fakeDesktop>['desktop'];
let added: unknown;
let git: GitStatus;

const candidate = (path: string, isAdded = false) => ({
  path,
  name: path || 'Projetos',
  markers: { claude: false, git: true, technologies: [] },
  added: isAdded,
});

beforeEach(() => {
  git = { state: 'OK', branch: 'main', commit: 'abc', changes: 2, message: null };
  projects = [project('p1', 'E:\\Projetos\\erp')];
  desktop = fakeDesktop().desktop;
  fakeBackend({
    'GET /api/projects': () => projects,
    'GET /api/projects/p1/git': () => git,
    'GET /api/projects/p2/git': () => git,
    'GET /api/projects/p3/git': () => git,
    'DELETE /api/projects/p1': () => {
      projects = [];
    },
    'GET /api/projects/p1/entries': ({ url }) => ({
      entries:
        url.searchParams.get('path') === 'src'
          ? [{ name: 'Main.pas', type: 'FILE', size: 2048 }]
          : [
              { name: 'src', type: 'DIRECTORY', size: null },
              { name: 'atalho', type: 'LINK', size: null },
            ],
      truncated: false,
    }),
    'GET /api/authorized-directories/d1/candidates': () => ({
      candidates: [candidate(''), candidate('api'), candidate('erp', true), candidate('site')],
      partial: true,
    }),
    'POST /api/authorized-directories/d1/projects': ({ body }) => {
      added = body;
      projects = [...projects, project('p2', 'E:\\Projetos\\api')];
      return [projects[1]];
    },
  });
});

it('orienta quando não há projetos', async () => {
  projects = [];
  renderAt(<ProjectsView />);
  expect(await screen.findByText('Nenhum projeto ainda')).toBeVisible();
});

it('adiciona um projeto individual e o seleciona', async () => {
  renderAt(<ProjectsView />);
  await screen.findByRole('heading', { name: 'erp' });
  desktop.addProject.mockImplementationOnce(async () => {
    projects = [project('p3', 'D:\\solo'), ...projects];
    return { status: 'done', value: projects[0]! };
  });
  await userEvent.click(screen.getByRole('button', { name: 'Adicionar' }));
  await userEvent.click(screen.getByRole('button', { name: /^Um projeto/ }));
  expect(await screen.findByRole('heading', { name: 'solo' })).toBeVisible();
});

it('mostra o motivo quando a pasta é recusada', async () => {
  desktop.addProject.mockResolvedValueOnce({ status: 'rejected', message: 'Pasta de rede.' });
  renderAt(<ProjectsView />);
  await userEvent.click(screen.getByRole('button', { name: 'Adicionar' }));
  await userEvent.click(screen.getByRole('button', { name: /^Um projeto/ }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Pasta de rede.');
});

it('adiciona de um diretório só o que for confirmado', async () => {
  desktop.addDirectory.mockResolvedValueOnce({
    status: 'done',
    value: directory('d1', 'E:\\Projetos'),
  });
  renderAt(<ProjectsView />);
  await userEvent.click(screen.getByRole('button', { name: 'Adicionar' }));
  await userEvent.click(screen.getByRole('button', { name: /vários projetos/ }));

  expect(await screen.findByText(/a busca parou antes do fim/)).toBeVisible();
  expect(screen.getByRole('checkbox', { name: /a própria pasta/ })).not.toBeChecked();
  expect(screen.getByRole('checkbox', { name: /erp/ })).toBeDisabled();
  await userEvent.click(screen.getByRole('checkbox', { name: /site/ }));
  await userEvent.click(screen.getByRole('button', { name: 'Adicionar 1 projeto' }));

  expect(await screen.findByRole('heading', { name: 'api' })).toBeVisible();
  expect(added).toEqual({ paths: ['api'] });
});

it('navega pelos arquivos e volta pelo caminho', async () => {
  renderAt(<ProjectsView />);
  await userEvent.click(await screen.findByRole('tab', { name: 'Arquivos' }));
  await userEvent.click(await screen.findByRole('button', { name: /src/ }));
  expect(await screen.findByText('2 KB')).toBeVisible();

  const path = screen.getByRole('navigation', { name: 'Caminho' });
  expect(path).toHaveFocus();
  await userEvent.click(within(path).getByRole('button', { name: 'erp' }));
  expect(await screen.findByText('link, não seguido')).toBeVisible();
  expect(screen.queryByRole('button', { name: /atalho/ })).not.toBeInTheDocument();
});

it('troca de aba pelas setas do teclado', async () => {
  renderAt(<ProjectsView />);
  (await screen.findByRole('tab', { name: 'Visão geral' })).focus();
  await userEvent.keyboard('{End}');
  expect(screen.getByRole('tab', { name: 'Arquivos' })).toHaveFocus();
  expect(await screen.findByRole('button', { name: /src/ })).toBeVisible();
});

it('abre em outro programa e mostra a falha', async () => {
  desktop.openProject.mockResolvedValueOnce('Não foi possível abrir o programa.');
  renderAt(<ProjectsView />);
  await userEvent.click(await screen.findByRole('button', { name: 'VS Code' }));
  expect(desktop.openProject).toHaveBeenCalledWith('p1', 'vscode');
  expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível abrir');
});

it('só remove depois de confirmar a consequência', async () => {
  renderAt(<ProjectsView />);
  await userEvent.click(await screen.findByRole('button', { name: 'Remover da lista' }));
  expect(screen.getByText(/Nenhum arquivo é apagado/)).toBeVisible();
  expect(screen.getByRole('button', { name: 'Cancelar' })).toHaveFocus();
  await userEvent.click(screen.getByRole('button', { name: 'Remover' }));
  expect(await screen.findByText('Nenhum projeto ainda')).toBeVisible();
});

it('mantém o projeto cuja pasta sumiu e relê ao voltar para a janela', async () => {
  projects = [project('p1', 'E:\\Projetos\\erp', { available: false })];
  renderAt(<ProjectsView />);
  expect(await screen.findByText('A pasta do projeto não foi encontrada')).toBeVisible();

  projects = [project('p1', 'E:\\Projetos\\erp')];
  act(() => void window.dispatchEvent(new Event('focus')));
  expect(await screen.findByRole('tab', { name: 'Arquivos' })).toBeVisible();
});

it('mostra a falha da lista', async () => {
  fakeBackend({ 'GET /api/projects': () => problem(500, 'Banco indisponível.') });
  renderAt(<ProjectsView />);
  expect(await screen.findByRole('alert')).toHaveTextContent('Banco indisponível.');
});

it('mostra branch e pendências na lista e na visão geral', async () => {
  renderAt(<ProjectsView />);
  expect(await screen.findByRole('button', { name: /erp.*main, 2 pendências/ })).toBeVisible();
  expect(screen.getByText('Branch main, 2 alterações pendentes')).toBeVisible();
});

it('explica por que um repositório não foi consultado', async () => {
  git = {
    state: 'REFUSED',
    branch: null,
    commit: null,
    changes: 0,
    message: 'Aponta para a rede.',
  };
  renderAt(<ProjectsView />);
  expect(await screen.findByText('Não consultado. Aponta para a rede.')).toBeVisible();
});
