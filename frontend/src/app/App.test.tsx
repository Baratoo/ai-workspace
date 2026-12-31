import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { StrictMode } from 'react';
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

it('uma consulta atrasada não apaga um aviso de falha mais recente', async () => {
  const { desktop, notify } = fakeDesktop();
  const answers: ((state: { status: 'starting' }) => void)[] = [];
  desktop.getBackendState.mockImplementation(() => new Promise((resolve) => answers.push(resolve)));
  render(
    <StrictMode>
      <App />
    </StrictMode>,
  );
  act(() => notify({ status: 'failed', message: 'Parou.' }));
  await act(async () => answers.forEach((answer) => answer({ status: 'starting' })));
  expect(screen.getByRole('alert')).toHaveTextContent('Parou.');
});
