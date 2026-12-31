import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { AuthorizedDirectory, BackendState } from '@/lib/desktop';
import { App } from './App';

const project = { id: 'p1', path: 'E:\\Projetos\\erp', createdAt: '2026-12-31T12:00:00Z' };
const other = { id: 'p2', path: 'E:\\Projetos\\api', createdAt: '2026-12-31T12:00:00Z' };

let directories: AuthorizedDirectory[];
let notify: (state: BackendState) => void;
const fetchMock = vi.fn<(path: string, init?: RequestInit) => Promise<Response>>();
const desktop = {
  getBackendState: vi.fn(async (): Promise<BackendState> => ({ status: 'ready' })),
  onBackendState: vi.fn((listener: (state: BackendState) => void) => {
    notify = listener;
    return () => undefined;
  }),
  restartBackend: vi.fn(async () => undefined),
  chooseDirectory: vi.fn(),
  openLogs: vi.fn(async () => undefined),
};

beforeEach(() => {
  vi.clearAllMocks();
  directories = [project];
  fetchMock.mockImplementation(async (path, init) => {
    if (init?.method === 'DELETE') {
      directories = directories.filter(({ id }) => !path.endsWith(id));
      return new Response(null, { status: 204 });
    }
    if (path.endsWith('/authorized-directories')) return Response.json(directories);
    if (path.includes('/entries')) {
      const entries = path.endsWith('path=src')
        ? [{ name: 'Main.java', type: 'FILE', size: 2048 }]
        : [
            { name: 'src', type: 'DIRECTORY', size: null },
            { name: 'atalho', type: 'LINK', size: null },
          ];
      return Response.json({ entries, truncated: false });
    }
    throw new Error(`rota inesperada: ${path}`);
  });
  vi.stubGlobal('fetch', fetchMock);
  window.desktop = desktop;
});

describe('App', () => {
  it('não consulta a API antes de o serviço estar pronto', async () => {
    desktop.getBackendState.mockResolvedValueOnce({ status: 'starting' });
    render(<App />);
    expect(await screen.findByText('Iniciando serviço local')).toBeVisible();
    expect(fetchMock).not.toHaveBeenCalled();

    act(() => notify({ status: 'ready' }));
    expect(await screen.findByRole('button', { name: /src/ })).toBeVisible();
  });

  it('explica a falha do serviço e permite reiniciar', async () => {
    desktop.getBackendState.mockResolvedValueOnce({ status: 'failed', message: 'Causa provável.' });
    render(<App />);
    expect(await screen.findByRole('alert')).toHaveTextContent('Causa provável.');
    await userEvent.click(screen.getByRole('button', { name: 'Reiniciar serviço' }));
    expect(desktop.restartBackend).toHaveBeenCalledOnce();
  });
});

describe('Pastas', () => {
  it('orienta quando não há pasta autorizada', async () => {
    directories = [];
    render(<App />);
    expect(await screen.findByText('Nenhuma pasta autorizada')).toBeVisible();
  });

  it('navega para uma subpasta e volta pelo caminho', async () => {
    render(<App />);
    await userEvent.click(await screen.findByRole('button', { name: /src/ }));
    expect(await screen.findByText('Main.java')).toBeVisible();
    expect(screen.getByText('2 KB')).toBeVisible();
    expect(screen.getByRole('heading', { name: 'src' })).toHaveFocus();

    const path = screen.getByRole('navigation', { name: 'Caminho' });
    await userEvent.click(within(path).getByRole('button', { name: 'erp' }));
    expect(await screen.findByText('link, não seguido')).toBeVisible();
    expect(screen.queryByRole('button', { name: /atalho/ })).not.toBeInTheDocument();
  });

  it('seleciona a pasta recém-autorizada', async () => {
    render(<App />);
    await screen.findByRole('button', { name: /src/ });
    desktop.chooseDirectory.mockImplementationOnce(async () => {
      directories = [other, project];
      return { status: 'authorized', directory: other };
    });
    await userEvent.click(screen.getByRole('button', { name: 'Autorizar' }));
    expect(await screen.findByRole('heading', { name: 'api' })).toBeVisible();
  });

  it('mostra o motivo quando a pasta é recusada', async () => {
    render(<App />);
    desktop.chooseDirectory.mockResolvedValueOnce({
      status: 'rejected',
      message: 'Pasta de rede.',
    });
    await userEvent.click(await screen.findByRole('button', { name: 'Autorizar' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Pasta de rede.');
  });

  it('remove o acesso', async () => {
    render(<App />);
    await userEvent.click(await screen.findByRole('button', { name: 'Remover acesso' }));
    await waitFor(() => expect(screen.getByText('Nenhuma pasta autorizada')).toBeVisible());
  });
});
