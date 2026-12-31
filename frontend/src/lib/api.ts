import type { AuthorizedDirectory } from './desktop';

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

async function request(path: string, method = 'GET'): Promise<Response> {
  const response = await fetch(path, { method });
  if (response.ok) return response;
  const problem = (await response.json().catch(() => ({}))) as { detail?: string };
  throw new Error(problem.detail ?? 'O serviço local não respondeu como esperado.');
}

const get = async <T>(path: string) => (await request(path)).json() as Promise<T>;

const DIRECTORIES = '/api/authorized-directories';

export const api = {
  systemStatus: () => get<SystemStatus>('/api/system/status'),
  directories: () => get<AuthorizedDirectory[]>(DIRECTORIES),
  entries: (id: string, segments: string[]) =>
    get<Listing>(`${DIRECTORIES}/${id}/entries?path=${encodeURIComponent(segments.join('/'))}`),
  revoke: async (id: string) => {
    await request(`${DIRECTORIES}/${id}`, 'DELETE');
  },
};
