import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { api, type ChangedFile } from '@/lib/api';
import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { ChangedFiles, type FileRow } from './ChangedFiles';

const changeLabels = { ADDED: 'adicionado', MODIFIED: 'modificado', DELETED: 'removido' };

export function fileRows(
  projectId: string,
  files: ChangedFile[],
  from: string | null,
  to: string,
): FileRow[] {
  return files.map(({ change, path, oldPath }) => ({
    path,
    label: change === 'RENAMED' ? `renomeado de ${oldPath}` : changeLabels[change],
    removed: change === 'DELETED',
    load: () => api.gitFile(projectId, { from, to, path, oldPath }),
  }));
}

export function CommitDetails({
  projectId,
  hash,
  onClose,
}: {
  projectId: string;
  hash: string;
  onClose: () => void;
}) {
  const [commit] = useLoad(`commit:${hash}`, () => api.gitCommit(projectId, hash));
  return (
    <Loaded load={commit} waiting="Lendo o commit…">
      {({ subject, body, author, email, date, parents, files }) => (
        <>
          <Toolbar>
            <FocusedHeading>{subject}</FocusedHeading>
            <Button onClick={onClose}>Voltar</Button>
          </Toolbar>
          <div className="overflow-y-auto pb-6">
            <div className="px-5 py-4 select-text">
              {body !== '' && <p className="mb-3 max-w-[75ch] whitespace-pre-wrap">{body}</p>}
              <p className="text-sm text-muted-foreground">
                {author} ({email}), {formatDateTime(date)}
              </p>
              <p className="font-mono text-xs break-all text-muted-foreground">{hash}</p>
              {parents.length > 1 && (
                <p className="mt-2 text-sm text-muted-foreground">
                  É um merge. As diferenças são em relação ao primeiro pai.
                </p>
              )}
            </div>
            {files?.length === 0 ? (
              <p className="px-5 text-muted-foreground">
                Nenhum arquivo deste projeto mudou neste commit.
              </p>
            ) : (
              <ChangedFiles
                id={hash}
                files={fileRows(projectId, files ?? [], parents[0] ?? null, hash)}
              />
            )}
          </div>
        </>
      )}
    </Loaded>
  );
}
