import type { AuthorizedDirectory, Project } from './desktop';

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
  message: string | null;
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

export type Scope = 'MANAGED' | 'LOCAL' | 'PROJECT' | 'USER';

export interface InventoryItem {
  kind: 'INSTRUCTIONS' | 'RULE' | 'SETTING' | 'HOOK' | 'SKILL' | 'COMMAND' | 'AGENT' | 'MCP';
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

export interface SkillEntry {
  path: string;
  size: number | null;
  readable: boolean;
}

export interface SkillFinding {
  level: 'BLOCKING' | 'ATTENTION' | 'INFO';
  code: string;
  title: string;
  items: string[];
}

export interface SkillDetails {
  files: SkillEntry[];
  truncated: boolean;
  findings: SkillFinding[];
  /** Só em Skills instaladas pelo aplicativo. */
  origin?: { url: string; commit: string; installedAt: string; modified: boolean } | null;
}

export interface SkillSource {
  id: string;
  repository: string;
  commit: string;
  /** `path` é a pasta no repositório; vazio é a raiz. */
  skills: { path: string; name: string }[];
}

export interface SkillPreview extends SkillDetails {
  name: string;
  description: string | null;
  /** Prova do que foi mostrado; o backend recusa instalar outra coisa. */
  fingerprint: string;
  alreadyExists: boolean;
  personalWins: boolean;
}

export interface RemovedSkill {
  id: string;
  name: string;
  removedAt: string;
}

/** Texto do arquivo, ou o motivo de não poder ser mostrado. */
export interface FileContent {
  text: string | null;
  problem: string | null;
}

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

const skills = (projectId: string) => `${PROJECTS}/${projectId}/skills`;
const imports = (projectId: string) => `${PROJECTS}/${projectId}/skill-imports`;
const skillQuery = ({ kind, scope, name }: InventoryItem) =>
  new URLSearchParams({ kind, scope, name }).toString();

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
  skills: (projectId: string) => get<Inventory>(skills(projectId)),
  skillDetails: (projectId: string, item: InventoryItem) =>
    get<SkillDetails>(`${skills(projectId)}/details?${skillQuery(item)}`),
  skillFile: (projectId: string, item: InventoryItem, path: string) =>
    get<FileContent>(
      `${skills(projectId)}/file?${skillQuery(item)}&path=${encodeURIComponent(path)}`,
    ),
  removeSkill: (projectId: string, name: string) =>
    remove(`${skills(projectId)}/imported/${encodeURIComponent(name)}`),
  removedSkills: (projectId: string) => get<RemovedSkill[]>(`${skills(projectId)}/removed`),
  restoreSkill: async (projectId: string, id: string) => {
    await request(`${skills(projectId)}/removed/${id}`, 'POST');
  },
  openSkillSource: (projectId: string, url: string) =>
    send<SkillSource>('POST', imports(projectId), { url }),
  prepareSkill: (projectId: string, id: string, path: string) =>
    send<SkillPreview>('POST', `${imports(projectId)}/${id}/prepare`, { path }),
  importedFile: (projectId: string, id: string, path: string) =>
    get<FileContent>(`${imports(projectId)}/${id}/file?path=${encodeURIComponent(path)}`),
  installSkill: (projectId: string, id: string, fingerprint: string) =>
    send<{ name: string }>('POST', `${imports(projectId)}/${id}/install`, { fingerprint }),
  personalConfig: () => get<{ allowed: boolean; path: string }>('/api/personal-config'),
  revokePersonalConfig: () => remove('/api/personal-config'),
  entries: (id: string, segments: string[]) =>
    get<Listing>(`${PROJECTS}/${id}/entries?path=${encodeURIComponent(segments.join('/'))}`),
};
