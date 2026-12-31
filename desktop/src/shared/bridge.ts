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

export type Scope = 'MANAGED' | 'LOCAL' | 'PROJECT' | 'USER';
export const resourceKinds = ['SKILL', 'AGENT', 'RULE', 'COMMAND'] as const;
export type ResourceKind = (typeof resourceKinds)[number];

/** Endereço de um recurso. `projectId` é nulo fora do escopo do projeto. */
export interface ResourceRef {
  kind: ResourceKind;
  scope: Scope;
  projectId: string | null;
  path: string;
}

export interface OpenedImport {
  id: string;
  kind: ResourceKind;
  /** Nulo quando veio de uma pasta local. */
  repository: string | null;
  commit: string | null;
  details: RepositoryInfo | null;
  /** `path` é a pasta no repositório; vazio é a raiz. */
  candidates: { path: string; name: string }[];
}

export interface RepositoryInfo {
  fullName: string;
  description: string | null;
  license: string | null;
  stars: number;
  pushedAt: string | null;
  archived: boolean;
  url: string;
}

/** Mudança ou teste de um servidor MCP pelo comando oficial do Claude Code. */
export interface McpRequest {
  action: 'add' | 'remove' | 'check';
  projectId: string;
  scope: Scope;
  name: string;
  /** Só ao adicionar. */
  fields?: Record<string, unknown>;
}

/** Conta do GitHub. O token nunca faz parte do que a interface recebe. */
export type GitHubState =
  | { status: 'disconnected'; clientId: string | null; message: string | null }
  | { status: 'pending'; userCode: string; expiresAt: string }
  | { status: 'connected'; login: string; clientId: string };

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
  /** Confirma em diálogo nativo e só então executa. `value` descreve o resultado. */
  runMcp(request: McpRequest): Promise<Choice<string>>;
  /** Quais destes nomes faltam no computador. Nenhum valor é devolvido. */
  findMissing(
    variables: string[],
    commands: string[],
  ): Promise<{ variables: string[]; commands: string[] }>;
  getTheme(): Promise<Theme>;
  setTheme(theme: Theme): Promise<Theme>;
  /** Escolhe uma pasta de Skill ou um arquivo .md para inspecionar. Nada é gravado. */
  openLocalImport(kind: ResourceKind): Promise<Choice<OpenedImport>>;
  /** Salva uma cópia onde o usuário escolher no diálogo do sistema. */
  exportResource(resource: ResourceRef): Promise<Choice<null>>;
  /** Salva o template no arquivo que o usuário escolher. */
  exportTemplate(id: string, name: string): Promise<Choice<null>>;
  /** Guarda um template de um arquivo. Nada é aplicado a projeto algum. */
  importTemplate(): Promise<Choice<{ id: string }>>;
  /** Programas instalados que podem abrir um projeto. */
  getPrograms(): Promise<Program[]>;
  /** Devolve uma mensagem de erro ou nada. O caminho é obtido do backend pelo ID. */
  openProject(projectId: string, program: Program): Promise<string | undefined>;
  getGitHub(): Promise<GitHubState>;
  onGitHub(listener: (state: GitHubState) => void): () => void;
  /** Pede o código de login; o andamento chega por `onGitHub`. */
  connectGitHub(clientId: string): Promise<void>;
  cancelGitHub(): Promise<void>;
  /** Apaga o acesso guardado neste computador. */
  disconnectGitHub(): Promise<void>;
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
  runMcp: 'mcp:run',
  findMissing: 'environment:find-missing',
  getTheme: 'theme:get',
  setTheme: 'theme:set',
  openLocalImport: 'import:open-local',
  exportResource: 'resource:export',
  exportTemplate: 'template:export',
  importTemplate: 'template:import',
  getPrograms: 'project:programs',
  openProject: 'project:open',
  getGitHub: 'github:get-state',
  gitHub: 'github:state',
  connectGitHub: 'github:connect',
  cancelGitHub: 'github:cancel',
  disconnectGitHub: 'github:disconnect',
  openGitHub: 'github:open',
  openLogs: 'logs:open',
} as const;
