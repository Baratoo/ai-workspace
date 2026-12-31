/** Contrato entre a interface e a camada desktop. É tudo o que a interface pode pedir ao sistema. */
export type BackendState =
  { status: 'starting' } | { status: 'ready' } | { status: 'failed'; message: string };

export interface AuthorizedDirectory {
  id: string;
  path: string;
  kind: 'PROJECT' | 'COLLECTION';
  createdAt: string;
}

export interface Project {
  id: string;
  directoryId: string;
  name: string;
  path: string;
  available: boolean;
  markers: { claude: boolean; git: boolean; technologies: string[] };
}

/** Resposta a um pedido que passa por um diálogo nativo. */
export type Choice<T> =
  { status: 'done'; value: T } | { status: 'cancelled' } | { status: 'rejected'; message: string };

export const themes = ['system', 'light', 'dark'] as const;
export type Theme = (typeof themes)[number];

export const programs = ['explorer', 'terminal', 'vscode', 'intellij'] as const;
export type Program = (typeof programs)[number];

export interface DesktopBridge {
  getBackendState(): Promise<BackendState>;
  onBackendState(listener: (state: BackendState) => void): () => void;
  restartBackend(): Promise<void>;
  addProject(): Promise<Choice<Project>>;
  addDirectory(): Promise<Choice<AuthorizedDirectory>>;
  /** Pede, em diálogo nativo, permissão para ler ou alterar a configuração pessoal. */
  allowPersonalConfig(write: boolean): Promise<Choice<null>>;
  getTheme(): Promise<Theme>;
  setTheme(theme: Theme): Promise<Theme>;
  /** Programas instalados que podem abrir um projeto. */
  getPrograms(): Promise<Program[]>;
  /** Devolve uma mensagem de erro ou nada. O caminho é obtido do backend pelo ID. */
  openProject(projectId: string, program: Program): Promise<string | undefined>;
  /** Abre no navegador uma página do GitHub; qualquer outro endereço é ignorado. */
  openGitHub(url: string): Promise<void>;
  openLogs(): Promise<void>;
}

export const channels = {
  getBackendState: 'backend:get-state',
  backendState: 'backend:state',
  restartBackend: 'backend:restart',
  addProject: 'project:add',
  addDirectory: 'directory:add',
  allowPersonalConfig: 'personal-config:allow',
  getTheme: 'theme:get',
  setTheme: 'theme:set',
  getPrograms: 'project:programs',
  openProject: 'project:open',
  openGitHub: 'github:open',
  openLogs: 'logs:open',
} as const;
