import type { AuthorizedDirectory, Project } from './desktop';

export interface SystemStatus {
  appVersion: string;
  javaVersion: string;
  sqliteVersion: string;
  schemaVersion: string;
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
  inventory: (id: string) => get<Inventory>(`${PROJECTS}/${id}/inventory`),
  personalConfig: () => get<{ allowed: boolean; path: string }>('/api/personal-config'),
  revokePersonalConfig: () => remove('/api/personal-config'),
  entries: (id: string, segments: string[]) =>
    get<Listing>(`${PROJECTS}/${id}/entries?path=${encodeURIComponent(segments.join('/'))}`),
};
