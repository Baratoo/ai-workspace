import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { DiffView } from '@/components/ui/diff-view';
import { ErrorMessage } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { api, type ChangePreview } from '@/lib/api';
import { cn } from '@/lib/utils';

const actionLabels = { CREATE: 'novo', UPDATE: 'alterado', DELETE: 'apagado' };

/** Última parada antes do disco: o que muda, em cada arquivo, e o que isso causa. */
export function ChangeReview({
  preview,
  onApplied,
  onCancel,
}: {
  preview: ChangePreview;
  onApplied: (operationId: string) => void;
  onCancel: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [accepted, setAccepted] = useState(false);

  async function apply() {
    setBusy(true);
    setError(undefined);
    try {
      onApplied((await api.applyChange(preview)).operationId);
    } catch (failure) {
      setError((failure as Error).message);
      setBusy(false);
    }
  }

  return (
    <>
      <Toolbar>
        <FocusedHeading>{preview.title}</FocusedHeading>
        <Button disabled={busy} onClick={onCancel}>
          Cancelar
        </Button>
        <Button
          variant="primary"
          disabled={busy || (preview.widens && !accepted)}
          onClick={() => void apply()}
        >
          Confirmar
        </Button>
      </Toolbar>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      {preview.warnings.length > 0 && (
        <ul className="border-b bg-selected px-5 py-2.5">
          {preview.warnings.map((warning) => (
            <li key={warning}>{warning}</li>
          ))}
        </ul>
      )}
      {preview.widens && (
        <label className="flex items-start gap-2.5 border-b px-5 py-2.5">
          <input
            type="checkbox"
            className="mt-0.5 size-4 accent-primary"
            checked={accepted}
            onChange={(event) => setAccepted(event.target.checked)}
          />
          Entendo que esta mudança permite ao Claude fazer mais coisas sem perguntar.
        </label>
      )}
      <div role="region" aria-label="Diferenças" tabIndex={0} className="overflow-y-auto pb-6">
        {preview.files.map((file) => (
          <section key={file.path} aria-label={file.path} className="border-b">
            <h4 className="flex gap-3 px-5 pt-3">
              <span className="min-w-0 font-mono text-xs break-all select-text">{file.path}</span>
              <span
                className={cn(
                  'ml-auto shrink-0 text-sm text-muted-foreground',
                  file.action === 'DELETE' && 'text-destructive',
                )}
              >
                {actionLabels[file.action]}
              </span>
            </h4>
            {file.readable ? (
              <DiffView before={file.before ?? ''} after={file.after ?? ''} />
            ) : (
              <p className="px-5 py-3 text-muted-foreground">
                Arquivo binário ou grande demais para mostrar.
              </p>
            )}
          </section>
        ))}
      </div>
    </>
  );
}
