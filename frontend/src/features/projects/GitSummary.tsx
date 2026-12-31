import { api, type GitStatus } from '@/lib/api';
import { useLoad } from '@/lib/use-load';

const useGit = (projectId: string) =>
  useLoad(`git:${projectId}`, () => api.git(projectId), { refreshOnFocus: true })[0];

const position = ({ branch, commit }: GitStatus) =>
  branch ?? (commit === null ? 'sem commits' : `commit ${commit.slice(0, 7)}`);

/** Branch e pendências em uma linha, para a lista. Falhas ficam para a visão geral. */
export function GitSummary({ projectId }: { projectId: string }) {
  const git = useGit(projectId);
  if (git.status !== 'ready' || git.data.state !== 'OK') return null;
  const { changes } = git.data;
  return (
    <span className="block truncate text-xs text-muted-foreground">
      {position(git.data)}
      {changes > 0 && `, ${changes} ${changes === 1 ? 'pendência' : 'pendências'}`}
    </span>
  );
}

export function GitDetails({ projectId }: { projectId: string }) {
  const git = useGit(projectId);
  if (git.status === 'loading') return <span className="delayed-notice">Consultando…</span>;
  if (git.status === 'error') return git.message;
  return describe(git.data);
}

function describe(status: GitStatus): string {
  switch (status.state) {
    case 'NOT_REPOSITORY':
      return 'Não é um repositório';
    case 'UNAVAILABLE':
    case 'FAILED':
      return status.message ?? '';
    case 'REFUSED':
      return `Não consultado. ${status.message}`;
    case 'OK': {
      const { branch, changes } = status;
      const place = branch === null ? `Sem branch, em ${position(status)}` : `Branch ${branch}`;
      if (changes === 0) return `${place}, nada pendente`;
      return `${place}, ${changes} ${changes === 1 ? 'alteração pendente' : 'alterações pendentes'}`;
    }
  }
}
