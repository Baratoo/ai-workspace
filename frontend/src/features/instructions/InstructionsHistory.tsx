import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { DiffView } from '@/components/ui/diff-view';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { api, type InstructionsDocument } from '@/lib/api';
import { formatDateTime, formatSize } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { Toolbar } from '@/components/ui/toolbar';

interface Props {
  projectId: string;
  document: InstructionsDocument;
  onClose: () => void;
  onRestored: () => void;
}

/** Versões que o aplicativo guardou antes de cada gravação. */
export function InstructionsHistory({ projectId, document, onClose, onRestored }: Props) {
  const [backups] = useLoad('backups', () => api.backups(projectId, document.key));
  const [chosen, setChosen] = useState<string>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);

  async function restore(id: string) {
    setBusy(true);
    setError(undefined);
    try {
      await api.restoreBackup(projectId, document.key, id, document.hash);
      onRestored();
    } catch (failure) {
      setError((failure as Error).message);
      setBusy(false);
    }
  }

  return (
    <Loaded load={backups} waiting="Lendo o histórico…">
      {(items) => {
        const selected = items.find(({ id }) => id === chosen) ?? items[0];
        return (
          <>
            <Toolbar>
              <FocusedHeading>Versões anteriores</FocusedHeading>
              <Button disabled={busy} onClick={onClose}>
                Voltar
              </Button>
              {selected && (
                <Button variant="primary" disabled={busy} onClick={() => void restore(selected.id)}>
                  Restaurar esta versão
                </Button>
              )}
            </Toolbar>
            {error !== undefined && (
              <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>
            )}
            {selected ? (
              <div className="grid min-h-0 flex-1 grid-cols-[190px_1fr]">
                <ul aria-label="Versões" className="overflow-y-auto border-r py-1.5">
                  {items.map(({ id, createdAt, size }) => (
                    <li key={id}>
                      <button
                        type="button"
                        aria-current={id === selected.id || undefined}
                        onClick={() => setChosen(id)}
                        className={cn(
                          'block w-full px-5 py-1.5 text-left transition-colors',
                          id === selected.id ? 'bg-selected' : 'hover:bg-hover',
                        )}
                      >
                        <span className="block tabular-nums">{formatDateTime(createdAt)}</span>
                        <span className="block text-xs text-muted-foreground">
                          {formatSize(size)}
                        </span>
                      </button>
                    </li>
                  ))}
                </ul>
                <div className="overflow-y-auto">
                  <p className="px-5 pt-3 text-sm text-muted-foreground">
                    O que muda no arquivo atual se esta versão for restaurada:
                  </p>
                  <Comparison
                    projectId={projectId}
                    fileKey={document.key}
                    backupId={selected.id}
                    current={document.text}
                  />
                </div>
              </div>
            ) : (
              <p className="px-5 py-4 text-muted-foreground">
                Nenhuma versão guardada. O aplicativo guarda a versão atual sempre que você salva.
              </p>
            )}
          </>
        );
      }}
    </Loaded>
  );
}

function Comparison({
  projectId,
  fileKey,
  backupId,
  current,
}: {
  projectId: string;
  fileKey: string;
  backupId: string;
  current: string;
}) {
  const [text] = useLoad(backupId, () => api.backupText(projectId, fileKey, backupId));
  return (
    <Loaded load={text} waiting="Lendo a versão…">
      {(content) => <DiffView before={current} after={content} />}
    </Loaded>
  );
}
