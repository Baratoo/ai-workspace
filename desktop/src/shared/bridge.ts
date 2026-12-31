/** Contrato entre a interface e a camada desktop. É tudo o que a interface pode pedir ao sistema. */
export type BackendState =
  { status: 'starting' } | { status: 'ready' } | { status: 'failed'; message: string };

export interface AuthorizedDirectory {
  id: string;
  path: string;
  createdAt: string;
}

export type ChooseDirectoryResult =
  | { status: 'authorized'; directory: AuthorizedDirectory }
  | { status: 'cancelled' }
  | { status: 'rejected'; message: string };

export interface DesktopBridge {
  getBackendState(): Promise<BackendState>;
  onBackendState(listener: (state: BackendState) => void): () => void;
  restartBackend(): Promise<void>;
  chooseDirectory(): Promise<ChooseDirectoryResult>;
  openLogs(): Promise<void>;
}

export const channels = {
  getBackendState: 'backend:get-state',
  backendState: 'backend:state',
  restartBackend: 'backend:restart',
  chooseDirectory: 'directory:choose',
  openLogs: 'logs:open',
} as const;
