import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it } from 'vitest';
import { fakeBackend, fakeDesktop, project } from '@/test-utils';
import { App } from './App';

it('não consulta a API antes de o serviço estar pronto', async () => {
  const fetchMock = fakeBackend({
    'GET /api/projects': () => [
      project('p1', 'E:\\erp', { markers: { claude: false, git: false, technologies: [] } }),
    ],
    'GET /api/projects/p1/git': () => ({ state: 'NOT_REPOSITORY' }),
  });
  const { desktop, notify } = fakeDesktop();
  desktop.getBackendState.mockResolvedValueOnce({ status: 'starting' });
  render(<App />);
  expect(await screen.findByText('Iniciando serviço local')).toBeVisible();
  expect(fetchMock).not.toHaveBeenCalled();

  act(() => notify({ status: 'ready' }));
  expect(await screen.findByRole('heading', { name: 'erp' })).toBeVisible();
});

it('explica a falha do serviço e permite reiniciar', async () => {
  const { desktop } = fakeDesktop();
  desktop.getBackendState.mockResolvedValueOnce({ status: 'failed', message: 'Causa provável.' });
  render(<App />);
  expect(await screen.findByRole('alert')).toHaveTextContent('Causa provável.');
  await userEvent.click(screen.getByRole('button', { name: 'Reiniciar serviço' }));
  expect(desktop.restartBackend).toHaveBeenCalledOnce();
});
