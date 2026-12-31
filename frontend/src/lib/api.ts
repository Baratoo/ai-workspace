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
  entries: (id: string, segments: string[]) =>
    get<Listing>(`${PROJECTS}/${id}/entries?path=${encodeURIComponent(segments.join('/'))}`),
};
