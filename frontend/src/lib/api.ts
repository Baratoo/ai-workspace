import type {
  AuthorizedDirectory,
  OpenedImport,
  Project,
  RepositoryInfo,
  ResourceKind,
  ResourceRef,
  Scope,
} from './desktop';

export interface SystemStatus {
  appVersion: string;
  javaVersion: string;
  sqliteVersion: string;
  schemaVersion: string;
  gitVersion: string | null;
}

export interface GitStatus {
  state: 'OK' | 'NOT_REPOSITORY' | 'UNAVAILABLE' | 'REFUSED' | 'FAILED';
  /** Nulo quando o repositório está em um commit sem branch. */
  branch: string | null;
  commit: string | null;
  changes: number;
  files: PendingFile[];
  /** Branch remota acompanhada. */
  upstream: string | null;
  /** Contagens conforme o último fetch; o aplicativo não consulta a rede. */
  ahead: number;
  behind: number;
  lastFetch: string | null;
  message: string | null;
}

export interface PendingFile {
  kind: 'ADDED' | 'MODIFIED' | 'DELETED' | 'UNTRACKED' | 'CONFLICT';
  path: string;
  staged: boolean;
}

/** Caminhos relativos ao repositório. `oldPath` só existe em renomeações. */
export interface ChangedFile {
  change: 'ADDED' | 'MODIFIED' | 'DELETED' | 'RENAMED';
  path: string;
  oldPath: string | null;
}

export interface Commit {
  hash: string;
  parents: string[];
  author: string;
  email: string;
  date: string;
  subject: string;
  body: string;
  files: ChangedFile[] | null;
}

export interface GitOverview {
  branches: {
    name: string;
    remote: boolean;
    current: boolean;
    commit: string;
    upstream: string | null;
    date: string | null;
  }[];
  remotes: { name: string; url: string }[];
  unpushed: Commit[];
}

export interface FileVersions {
  before: string | null;
  after: string | null;
  readable: boolean;
}

export type AiChangeKind =
  | 'INSTRUCTIONS'
  | 'SKILL'
  | 'AGENT'
  | 'RULE'
  | 'COMMAND'
  | 'HOOK'
  | 'PERMISSION'
  | 'SETTING'
  | 'MCP'
  | 'OTHER';

/** Uma mudança no ambiente de IA, em termos do Claude Code e não de arquivos. */
export interface AiChange {
  kind: AiChangeKind;
  action: 'ADDED' | 'MODIFIED' | 'REMOVED';
  name: string;
  details: string[];
  files: string[];
}

export interface TimelineEntry {
  type: 'COMMIT' | 'OPERATION' | 'LOCAL';
  projectId: string | null;
  projectName: string | null;
  at: string;
  title: string | null;
  author: string | null;
  commit: string | null;
  operationId: string | null;
  undone: boolean;
  localId: number | null;
  changes: AiChange[];
}

export interface Timeline {
  entries: TimelineEntry[];
  more: boolean;
  problems: string[];
}

export interface TimelineFilter {
  projectId?: string;
  from?: string;
  before?: string;
  kinds?: AiChangeKind[];
  /** Inclui commits que não tocam no ambiente de IA. */
  code?: boolean;
}

export interface DirectoryEntry {
  name: string;
  type: 'DIRECTORY' | 'FILE' | 'LINK';
  size: number | null;
}

export interface Listing {
  entries: DirectoryEntry[];
  truncated: boolean;
}

export interface Candidate {
  /** Relativo ao diretório; vazio é o próprio diretório. */
  path: string;
  name: string;
  markers: Project['markers'];
  added: boolean;
}

export interface InventoryItem {
  kind:
    | 'INSTRUCTIONS'
    | 'RULE'
    | 'SETTING'
    | 'HOOK'
    | 'SKILL'
    | 'COMMAND'
    | 'AGENT'
    | 'MCP'
    | 'PLUGIN'
    | 'OUTPUT_STYLE'
    | 'WORKFLOW';
  name: string;
  scope: Scope;
  file: string;
  status: 'ACTIVE' | 'COMBINED' | 'OVERRIDDEN' | 'IGNORED' | 'UNVERIFIED';
  values: string[];
  note: string | null;
}

export interface Inventory {
  personalIncluded: boolean;
  items: InventoryItem[];
  problems: { file: string; message: string }[];
}

export interface InstructionsSummary {
  key: string;
  path: string;
  exists: boolean;
}

export interface InstructionsDocument extends InstructionsSummary {
  editable: boolean;
  /** Por que é somente leitura. */
  reason: string | null;
  text: string;
  /** Versão no disco; nulo se o arquivo não existe. */
  hash: string | null;
}

export interface Backup {
  id: string;
  size: number;
  createdAt: string;
}

/** Uma prévia só vale para o que mostrou: `fingerprint` volta na confirmação. */
export interface ChangePreview {
  id: string;
  title: string;
  warnings: string[];
  /** Amplia permissões; pede uma confirmação própria. */
  widens: boolean;
  fingerprint: string;
  files: {
    path: string;
    action: 'CREATE' | 'UPDATE' | 'DELETE';
    before: string | null;
    after: string | null;
    readable: boolean;
  }[];
}

export interface Operation {
  id: string;
  projectId: string | null;
  type: string;
  title: string;
  createdAt: string;
  undoneAt: string | null;
}

export interface Finding {
  level: 'BLOCKING' | 'ATTENTION' | 'INFO';
  code: string;
  title: string;
  items: string[];
}

export interface FileEntry {
  path: string;
  size: number | null;
  readable: boolean;
}

/** Texto e versão do arquivo, ou o motivo de não poder ser mostrado ou editado. */
export interface FileContent {
  text: string | null;
  hash: string | null;
  problem: string | null;
}

/** Valores iguais em `fingerprint` são cópias idênticas. */
export interface ResourceItem extends ResourceRef {
  projectName: string | null;
  name: string;
  description: string | null;
  fingerprint: string;
  labels: string[];
  imported: boolean;
}

export interface ResourceDetails {
  name: string;
  description: string | null;
  files: FileEntry[];
  /** Falso se há links, arquivos grandes ou em excesso; o aplicativo não altera a pasta. */
  complete: boolean;
  findings: Finding[];
  origin: { url: string; commit: string; installedAt: string; modified: boolean } | null;
}

export interface ResourceVersion {
  operationId: string;
  title: string;
  createdAt: string;
}

export interface SkillUpdate {
  state: 'UP_TO_DATE' | 'AVAILABLE' | 'REMOVED_UPSTREAM';
  installedCommit: string;
  remoteCommit: string;
  remoteChanges: string[];
  localChanges: string[];
}

export type HeaderValue = string | number | boolean | string[] | null;

export interface HeaderEdit {
  text: string;
  fields: Record<string, unknown>;
  valid: boolean;
}

export interface PreparedImport {
  name: string;
  description: string | null;
  files: FileEntry[];
  findings: Finding[];
  exists: boolean;
  blocked: boolean;
  warnings: string[];
  /** Amplia permissões; pede uma confirmação própria. */
  widens: boolean;
  reason: string | null;
  /** Prévia a confirmar; nula quando não pode ser instalado. */
  changeId: string | null;
  fingerprint: string | null;
}

export interface RemovedSkill {
  id: string;
  name: string;
  removedAt: string;
}

/** Onde um recurso será gravado. */
export interface Target {
  scope: Scope;
  projectId: string | null;
}

/** Um settings.json: do projeto, local ou pessoal. */
export interface ConfigFile {
  target: Target;
  label: string;
  exists: boolean;
  hash: string | null;
  problem: string | null;
}

export type Fields = Record<string, unknown>;

export interface HookRef {
  target: Target;
  event: string;
  group: number;
  index: number;
  fingerprint: string;
}

export interface Hook {
  ref: HookRef;
  matcher: string;
  fields: Fields;
  hidden: boolean;
  risks: string[];
  /** Arquivos que têm o mesmo hook. */
  conflicts: string[];
}

export interface Hooks {
  hooks: Hook[];
  files: ConfigFile[];
  managed: InventoryItem[];
  events: string[];
}

export interface PermissionRule {
  scope: Scope;
  list: 'deny' | 'ask' | 'allow';
  text: string;
  fingerprint: string;
  shadowedBy: string | null;
}

/** Uma por vez. `removeAt` é a posição mostrada na tela. */
export type ListChange = { add: string } | { remove: string } | { removeAt: number };

export interface SettingKey {
  name: string;
  scopes: Scope[];
  type: 'BOOLEAN' | 'NUMBER' | 'STRING' | 'ENUM' | 'LIST' | 'JSON';
  options: string[];
}

export interface Settings {
  files: ConfigFile[];
  items: InventoryItem[];
  permissions: PermissionRule[];
  keys: SettingKey[];
}

export interface McpServer {
  name: string;
  type: string;
  command: string;
  args: string[];
  url: string;
  env: Record<string, string>;
  headers: Record<string, string>;
  extra: string[];
  variables: string[];
  literals: string[];
  problems: string[];
}

export interface Mcp {
  hash: string | null;
  problem: string | null;
  servers: McpServer[];
  items: InventoryItem[];
}

export type EnvironmentKind =
  'INSTRUCTIONS' | 'RULE' | 'SKILL' | 'AGENT' | 'HOOK' | 'PERMISSION' | 'SETTING' | 'MCP';

/** Peça do ambiente de um projeto ou de um template. */
export interface EnvironmentItem {
  id: string;
  kind: EnvironmentKind;
  key: string;
  /** Comando, valor ou quantidade de arquivos. */
  detail: string | null;
  /** Por que não pode ser levada. */
  problem: string | null;
}

/** EXTRA: só o destino tem. */
export interface ComparedItem extends EnvironmentItem {
  state: 'SAME' | 'NEW' | 'CONFLICT' | 'EXTRA';
}

export interface TemplateSummary {
  id: string;
  name: string;
  description: string;
  items: number;
  updatedAt: string;
}

export interface Template {
  id: string;
  name: string;
  description: string;
  items: EnvironmentItem[];
}

/** O que levar. Conflitos só são substituídos se estiverem também em `replace`. */
export interface Selection {
  items: string[];
  replace: string[];
}

export type GitHubEntryState =
  | 'OPEN'
  | 'DRAFT'
  | 'MERGED'
  | 'CLOSED'
  | 'PRERELEASE'
  | 'PUBLISHED'
  | 'PROTECTED'
  | 'PENDING'
  | 'SUCCESS'
  | 'FAILURE'
  | 'CANCELLED'
  | 'SKIPPED'
  | 'ACTION_REQUIRED';

/** Item de qualquer lista do GitHub. `label` é número, tag ou hash curto. */
export interface GitHubEntry {
  id: string;
  label: string | null;
  title: string;
  author: string | null;
  date: string | null;
  state: GitHubEntryState | null;
  detail: string | null;
  url: string;
  sha: string | null;
}

export interface GitHubLimit {
  total: number;
  remaining: number;
  resetAt: string;
}

export interface GitHubPage<T> {
  items: T[];
  more: boolean;
  limit: GitHubLimit | null;
}

export interface GitHubRepository {
  owner: string;
  name: string;
  description: string;
  isPrivate: boolean;
  archived: boolean;
  defaultBranch: string;
  pushedAt: string;
  url: string;
}

export interface GitHubRemote {
  remote: string;
  owner: string;
  name: string;
}

export type GitHubList = 'pulls' | 'issues' | 'commits' | 'branches' | 'releases' | 'runs';

/** Erro da API com o código estável que a interface pode tratar. */
export class ApiError extends Error {
  constructor(
    message: string,
    readonly code?: string,
  ) {
    super(message);
  }
}

async function request(path: string, method = 'GET', body?: unknown): Promise<Response> {
  const response = await fetch(path, {
    method,
    ...(body !== undefined && {
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    }),
  });
  if (response.ok) return response;
  const problem = (await response.json().catch(() => ({}))) as { detail?: string; code?: string };
  throw new ApiError(
    problem.detail ?? 'O serviço local não respondeu como esperado.',
    problem.code,
  );
}

const get = async <T>(path: string) => (await request(path)).json() as Promise<T>;
const send = async <T>(method: string, path: string, body: unknown) =>
  (await request(path, method, body)).json() as Promise<T>;
const remove = async (path: string) => {
  await request(path, 'DELETE');
};

const DIRECTORIES = '/api/authorized-directories';
const PROJECTS = '/api/projects';

const instructions = (projectId: string, key = '') =>
  `${PROJECTS}/${projectId}/instructions${key && `/${key}`}`;

/** Monta a consulta só com o que tem valor. */
function query(parameters: Record<string, string | number | boolean | null | undefined>): string {
  const search = new URLSearchParams();
  for (const [name, value] of Object.entries(parameters)) {
    if (value !== null && value !== undefined && value !== false) search.set(name, String(value));
  }
  const text = search.toString();
  return text && `?${text}`;
}

const RESOURCES = '/api/resources';
const refQuery = ({ kind, scope, projectId, path }: ResourceRef) =>
  new URLSearchParams({ kind, scope, path, ...(projectId !== null && { projectId }) }).toString();
/** Só o endereço: itens de lista carregam mais campos. */
const refOf = ({ kind, scope, projectId, path }: ResourceRef): ResourceRef => ({
  kind,
  scope,
  projectId,
  path,
});
const plan = (action: string, body: object) =>
  send<ChangePreview>('POST', `${RESOURCES}/${action}`, body);

const configure = (action: string, body: object) =>
  send<ChangePreview>('POST', `/api/config/${action}`, body);

export const api = {
  systemStatus: () => get<SystemStatus>('/api/system/status'),
  directories: () => get<AuthorizedDirectory[]>(DIRECTORIES),
  revoke: (id: string) => remove(`${DIRECTORIES}/${id}`),
  candidates: (id: string) =>
    get<{ candidates: Candidate[]; partial: boolean }>(`${DIRECTORIES}/${id}/candidates`),
  addProjects: (directoryId: string, paths: string[]) =>
    send<Project[]>('POST', `${DIRECTORIES}/${directoryId}/projects`, { paths }),
  projects: () => get<Project[]>(PROJECTS),
  removeProject: (id: string) => remove(`${PROJECTS}/${id}`),
  git: (id: string) => get<GitStatus>(`${PROJECTS}/${id}/git`),
  gitOverview: (id: string) => get<GitOverview>(`${PROJECTS}/${id}/git/overview`),
  gitLog: (
    id: string,
    options: { branch?: string; path?: string; skip?: number; limit?: number },
  ) => get<Commit[]>(`${PROJECTS}/${id}/git/log${query(options)}`),
  gitCommit: (id: string, hash: string) =>
    get<Commit>(`${PROJECTS}/${id}/git/commit${query({ hash })}`),
  gitCompare: (id: string, from: string, to: string) =>
    get<ChangedFile[]>(`${PROJECTS}/${id}/git/compare${query({ from, to })}`),
  /** Sem `from`, o arquivo não existia; sem `to`, vale a versão do disco. */
  gitFile: (
    id: string,
    file: { from: string | null; to: string | null; path: string; oldPath?: string | null },
  ) => get<FileVersions>(`${PROJECTS}/${id}/git/file${query(file)}`),
  timeline: ({ kinds, ...filter }: TimelineFilter) =>
    get<Timeline>(`/api/timeline${query({ ...filter, kinds: kinds?.join(',') || null })}`),
  localVersions: (id: number) => get<FileVersions>(`/api/timeline/local/${id}`),
  operationFiles: (id: string) => get<ChangePreview['files']>(`/api/operations/${id}/files`),
  compareEnvironment: (id: string, from: string, to: string) =>
    get<AiChange[]>(`${PROJECTS}/${id}/history/compare${query({ from, to })}`),
  inventory: (id: string) => get<Inventory>(`${PROJECTS}/${id}/inventory`),
  instructions: (projectId: string) => get<InstructionsSummary[]>(instructions(projectId)),
  openInstructions: (projectId: string, key: string) =>
    get<InstructionsDocument>(instructions(projectId, key)),
  saveInstructions: (projectId: string, key: string, text: string, baseHash: string | null) =>
    send<InstructionsDocument>('PUT', instructions(projectId, key), { text, baseHash }),
  backups: (projectId: string, key: string) =>
    get<Backup[]>(`${instructions(projectId, key)}/backups`),
  backupText: async (projectId: string, key: string, id: string) =>
    (await get<{ text: string }>(`${instructions(projectId, key)}/backups/${id}`)).text,
  restoreBackup: (projectId: string, key: string, id: string, baseHash: string | null) =>
    send<InstructionsDocument>('POST', `${instructions(projectId, key)}/backups/${id}/restore`, {
      baseHash,
    }),
  applyChange: ({ id, fingerprint }: { id: string; fingerprint: string }) =>
    send<{ operationId: string }>('POST', `/api/changes/${id}/apply`, { fingerprint }),
  operations: (projectId?: string) =>
    get<Operation[]>(`/api/operations${projectId ? `?projectId=${projectId}` : ''}`),
  planUndo: async (operationId: string) =>
    (await request(`/api/operations/${operationId}/undo`, 'POST')).json() as Promise<ChangePreview>,

  resources: (kind: ResourceKind) => get<ResourceItem[]>(`${RESOURCES}?kind=${kind}`),
  resourceDetails: (ref: ResourceRef) =>
    get<ResourceDetails>(`${RESOURCES}/details?${refQuery(ref)}`),
  resourceFile: (ref: ResourceRef, file: string) =>
    get<FileContent>(`${RESOURCES}/file?${refQuery(ref)}&file=${encodeURIComponent(file)}`),
  resourceVersions: (ref: ResourceRef) =>
    get<ResourceVersion[]>(`${RESOURCES}/versions?${refQuery(ref)}`),
  planCreate: (ref: ResourceRef, text: string) => plan('create', { ref: refOf(ref), text }),
  planSave: (ref: ResourceRef, file: string, text: string, baseHash: string | null) =>
    plan('save', { ref: refOf(ref), file, text, baseHash }),
  planDeleteFile: (ref: ResourceRef, file: string, baseHash: string) =>
    plan('delete-file', { ref: refOf(ref), file, baseHash }),
  planCopy: (ref: ResourceRef, target: Target, replace: boolean) =>
    plan('copy', { ref: refOf(ref), ...target, replace }),
  planRemove: (ref: ResourceRef) => plan('remove', { ref: refOf(ref) }),
  planRestore: (ref: ResourceRef, operationId: string) =>
    plan('restore', { ref: refOf(ref), operationId }),
  planUpdate: (ref: ResourceRef) => plan('update', { ref: refOf(ref) }),
  checkUpdate: (ref: ResourceRef) =>
    send<SkillUpdate>('POST', `${RESOURCES}/update-check`, { ref: refOf(ref) }),
  editHeader: (text: string, changes: Record<string, HeaderValue>) =>
    send<HeaderEdit>('POST', `${RESOURCES}/header`, { text, changes }),
  setLabels: async (kind: ResourceKind, name: string, labels: string[]) => {
    await request(`${RESOURCES}/labels`, 'PUT', { kind, name, labels });
  },

  openImport: (kind: ResourceKind, url: string) =>
    send<OpenedImport>('POST', '/api/imports', { kind, url }),
  prepareImport: (id: string, path: string, target: Target, replace: boolean) =>
    send<PreparedImport>('POST', `/api/imports/${id}/prepare`, { path, ...target, replace }),
  importedFile: (id: string, path: string) =>
    get<FileContent>(`/api/imports/${id}/file?path=${encodeURIComponent(path)}`),
  skillSources: () => get<string[]>('/api/skill-sources'),
  addSkillSource: async (url: string) => {
    await request('/api/skill-sources', 'POST', { url });
  },
  removeSkillSource: (repository: string) => remove(`/api/skill-sources/${repository}`),
  searchSkillSources: (query: string) =>
    get<RepositoryInfo[]>(`/api/skill-sources/search?query=${encodeURIComponent(query)}`),
  searchSkillFiles: (text: string) =>
    get<{ repository: string; path: string; url: string }[]>(
      `/api/github/skills${query({ query: text })}`,
    ),
  projectGitHub: (projectId: string) => get<GitHubRemote[]>(`${PROJECTS}/${projectId}/github`),
  gitHubRepositories: (page: number) =>
    get<GitHubPage<GitHubRepository>>(`/api/github/repositories?page=${page}`),
  gitHubList: (repository: string, list: GitHubList, filter: Record<string, string>) =>
    get<GitHubPage<GitHubEntry>>(`/api/github/repositories/${repository}/${list}${query(filter)}`),
  gitHubChecks: (repository: string, sha: string) =>
    get<GitHubPage<GitHubEntry>>(`/api/github/repositories/${repository}/checks?sha=${sha}`),
  removedSkills: (projectId: string) =>
    get<RemovedSkill[]>(`${PROJECTS}/${projectId}/skills/removed`),
  restoreSkill: async (projectId: string, id: string) => {
    await request(`${PROJECTS}/${projectId}/skills/removed/${id}`, 'POST');
  },
  hooks: (projectId: string) => get<Hooks>(`/api/config/hooks${query({ projectId })}`),
  planSaveHook: (body: {
    current: HookRef | null;
    target: Target;
    event: string;
    matcher: string;
    fields: Fields;
    baseHash: string | null;
  }) => configure('hooks/save', body),
  planRemoveHook: (ref: HookRef) => configure('hooks/remove', { ref }),
  planCopyHook: (ref: HookRef, target: Target) => configure('hooks/copy', { ref, target }),
  settings: (projectId: string) => get<Settings>(`/api/config/settings${query({ projectId })}`),
  /** Sem `value`, remove a chave. */
  planSetting: (file: ConfigFile, key: string, value: unknown) =>
    configure('settings/save', { target: file.target, key, value, baseHash: file.hash }),
  planListChange: (file: ConfigFile, key: string, change: ListChange) =>
    configure('settings/list', { target: file.target, key, ...change, baseHash: file.hash }),
  settingsVersions: ({ scope, projectId }: Target) =>
    get<ResourceVersion[]>(`/api/config/settings/versions${query({ scope, projectId })}`),
  planRestoreSettings: (target: Target, operationId: string) =>
    configure('settings/restore', { target, operationId }),
  mcp: (projectId: string) => get<Mcp>(`/api/config/mcp${query({ projectId })}`),
  planSaveServer: (body: {
    projectId: string;
    current: string | null;
    name: string;
    fields: Fields;
    baseHash: string | null;
  }) => configure('mcp/save', body),
  planRemoveServer: (projectId: string, name: string) =>
    configure('mcp/remove', { projectId, name }),
  planCopyServer: (projectId: string, name: string, targetId: string, replace: boolean) =>
    configure('mcp/copy', { projectId, name, targetId, replace }),
  templates: () => get<TemplateSummary[]>('/api/templates'),
  template: (id: string) => get<Template>(`/api/templates/${id}`),
  createTemplate: (body: {
    name: string;
    description: string;
    projectId?: string;
    items?: string[];
  }) => send<{ id: string }>('POST', '/api/templates', body),
  describeTemplate: async (id: string, name: string, description: string) => {
    await request(`/api/templates/${id}`, 'PUT', { name, description });
  },
  removeTemplate: (id: string) => remove(`/api/templates/${id}`),
  addTemplateItems: async (id: string, projectId: string, items: string[]) => {
    await request(`/api/templates/${id}/items`, 'POST', { projectId, items });
  },
  removeTemplateItems: async (id: string, items: string[]) => {
    await request(`/api/templates/${id}/items/remove`, 'POST', { items });
  },
  compareTemplate: (id: string, projectId: string) =>
    get<ComparedItem[]>(`/api/templates/${id}/compare${query({ projectId })}`),
  planApplyTemplate: (id: string, projectId: string, selection: Selection) =>
    send<ChangePreview>('POST', `/api/templates/${id}/apply`, { projectId, ...selection }),
  environment: (projectId: string) =>
    get<EnvironmentItem[]>(`/api/environment${query({ projectId })}`),
  compareProjects: (from: string, to: string) =>
    get<ComparedItem[]>(`/api/environment/compare${query({ from, to })}`),
  planCopyItems: (from: string, to: string, selection: Selection) =>
    send<ChangePreview>('POST', '/api/environment/copy', { from, to, ...selection }),
  personalConfig: () =>
    get<{ allowed: boolean; writable: boolean; path: string }>('/api/personal-config'),
  revokePersonalConfig: (write = false) => remove(`/api/personal-config${write ? '/write' : ''}`),
  entries: (id: string, segments: string[]) =>
    get<Listing>(`${PROJECTS}/${id}/entries?path=${encodeURIComponent(segments.join('/'))}`),
};
