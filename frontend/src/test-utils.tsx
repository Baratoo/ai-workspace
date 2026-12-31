import { render } from '@testing-library/react';
import type { ReactNode } from 'react';
import { vi } from 'vitest';
import { NavigationProvider, type Route } from '@/app/navigation';
import type { ChangePreview, GitStatus } from '@/lib/api';
import type {
  AuthorizedDirectory,
  BackendState,
  DesktopBridge,
  GitHubState,
  Project,
} from '@/lib/desktop';

export const project = (id: string, path: string, extra: Partial<Project> = {}): Project => ({
  id,
  directoryId: 'd1',
  name: path.slice(path.lastIndexOf('\\') + 1),
  path,
  available: true,
  markers: { claude: true, git: true, technologies: ['Delphi'] },
  ...extra,
});

export const directory = (id: string, path: string): AuthorizedDirectory => ({
  id,
  path,
  kind: 'COLLECTION',
  createdAt: '2026-12-31T12:00:00Z',
});

type Handler = (request: { url: URL; body: unknown }) => unknown;

/** Backend falso por rota ("GET /api/projects"). Devolver Response permite simular erros. */
export function fakeBackend(routes: Record<string, Handler>) {
  const fetchMock = vi.fn(async (path: string, init?: RequestInit): Promise<Response> => {
    const url = new URL(path, 'app://bundle');
    const key = `${init?.method ?? 'GET'} ${url.pathname}`;
    const handler = routes[key];
    if (!handler) throw new Error(`rota inesperada: ${key}`);
    const body = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined;
    const result = await handler({ url, body });
    if (result instanceof Response) return result;
    return result === undefined ? new Response(null, { status: 204 }) : Response.json(result);
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

export const problem = (status: number, detail: string, code = 'ERRO') =>
  Response.json({ detail, code }, { status });

const disconnected: GitHubState = { status: 'disconnected', clientId: null, message: null };

export function fakeDesktop(github: GitHubState = disconnected) {
  let notify: (state: BackendState) => void = () => undefined;
  const githubListeners = new Set<(state: GitHubState) => void>();
  const desktop = {
    getBackendState: vi.fn<DesktopBridge['getBackendState']>(async () => ({ status: 'ready' })),
    onBackendState: vi.fn<DesktopBridge['onBackendState']>((listener) => {
      notify = listener;
      return () => undefined;
    }),
    restartBackend: vi.fn<DesktopBridge['restartBackend']>(async () => undefined),
    addProject: vi.fn<DesktopBridge['addProject']>(async () => ({ status: 'cancelled' })),
    addDirectory: vi.fn<DesktopBridge['addDirectory']>(async () => ({ status: 'cancelled' })),
    allowPersonalConfig: vi.fn<DesktopBridge['allowPersonalConfig']>(async () => ({
      status: 'done',
      value: null,
    })),
    runMcp: vi.fn<DesktopBridge['runMcp']>(async () => ({ status: 'cancelled' })),
    findMissing: vi.fn<DesktopBridge['findMissing']>(async () => ({ variables: [], commands: [] })),
    getTheme: vi.fn<DesktopBridge['getTheme']>(async () => 'system'),
    setTheme: vi.fn<DesktopBridge['setTheme']>(async (theme) => theme),
    openLocalImport: vi.fn<DesktopBridge['openLocalImport']>(async () => ({ status: 'cancelled' })),
    exportResource: vi.fn<DesktopBridge['exportResource']>(async () => ({
      status: 'done',
      value: null,
    })),
    exportTemplate: vi.fn<DesktopBridge['exportTemplate']>(async () => ({
      status: 'done',
      value: null,
    })),
    importTemplate: vi.fn<DesktopBridge['importTemplate']>(async () => ({ status: 'cancelled' })),
    getPrograms: vi.fn<DesktopBridge['getPrograms']>(async () => ['explorer', 'vscode']),
    openProject: vi.fn<DesktopBridge['openProject']>(async () => undefined),
    getGitHub: vi.fn<DesktopBridge['getGitHub']>(async () => github),
    onGitHub: vi.fn<DesktopBridge['onGitHub']>((listener) => {
      githubListeners.add(listener);
      return () => githubListeners.delete(listener);
    }),
    connectGitHub: vi.fn<DesktopBridge['connectGitHub']>(async () => undefined),
    cancelGitHub: vi.fn<DesktopBridge['cancelGitHub']>(async () => undefined),
    disconnectGitHub: vi.fn<DesktopBridge['disconnectGitHub']>(async () => undefined),
    openGitHub: vi.fn<DesktopBridge['openGitHub']>(async () => undefined),
    openLogs: vi.fn<DesktopBridge['openLogs']>(async () => undefined),
  };
  window.desktop = desktop;
  return {
    desktop,
    notify: (state: BackendState) => notify(state),
    notifyGitHub: (state: GitHubState) => githubListeners.forEach((listener) => listener(state)),
  };
}

/** Monta uma tela que depende da navegação. */
export const renderAt = (ui: ReactNode, initial?: Route) =>
  render(<NavigationProvider {...(initial && { initial })}>{ui}</NavigationProvider>);

export const preview = (extra: Partial<ChangePreview> = {}): ChangePreview => ({
  id: 'c1',
  title: 'Alterar Skill deploy',
  warnings: [],
  widens: false,
  fingerprint: 'fp',
  files: [
    {
      path: '.claude/skills/deploy/SKILL.md',
      action: 'UPDATE',
      before: 'antes\n',
      after: 'depois\n',
      readable: true,
    },
  ],
  ...extra,
});

export const gitStatus = (extra: Partial<GitStatus> = {}): GitStatus => ({
  state: 'OK',
  branch: 'main',
  commit: 'c'.repeat(40),
  changes: 0,
  files: [],
  upstream: null,
  ahead: 0,
  behind: 0,
  lastFetch: null,
  message: null,
  ...extra,
});
