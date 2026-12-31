import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { DiffView } from '@/components/ui/diff-view';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { api, ApiError, type InstructionsDocument } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { getDraft, setDraft, type Draft } from './drafts';
import { InstructionsHistory } from './InstructionsHistory';

interface Props {
  projectId: string;
  fileKey: string;
  onSaved: () => void;
}

export function InstructionsEditor({ projectId, fileKey, onSaved }: Props) {
  const [document, reload] = useLoad(
    `document:${projectId}:${fileKey}`,
    () => api.openInstructions(projectId, fileKey),
    { refreshOnFocus: true },
  );
  return (
    <Loaded load={document} waiting="Abrindo o arquivo…">
      {(data) => (
        <LoadedEditor
          projectId={projectId}
          document={data}
          onChanged={() => {
            reload();
            onSaved();
          }}
          onReload={reload}
        />
      )}
    </Loaded>
  );
}

function LoadedEditor({
  projectId,
  document,
  onChanged,
  onReload,
}: {
  projectId: string;
  document: InstructionsDocument;
  onChanged: () => void;
  onReload: () => void;
}) {
  const draftKey = `${projectId}:${document.key}`;
  const [draft, setLocalDraft] = useState<Draft | undefined>(() => getDraft(draftKey));
  const [mode, changeMode] = useState<'edit' | 'review' | 'history'>('edit');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [saved, setSaved] = useState(false);
  // Só ao voltar de outro painel; abrir a aba não tira o foco dela.
  const [returned, setReturned] = useState(false);

  const text = draft?.text ?? document.text;
  const dirty = draft !== undefined && draft.text !== document.text;
  const changedOutside = dirty && draft.baseHash !== document.hash;

  function setMode(next: typeof mode) {
    changeMode(next);
    setReturned(next === 'edit');
  }

  function update(next: Draft | undefined) {
    setLocalDraft(next);
    setDraft(draftKey, next);
  }

  function edit(value: string) {
    setSaved(false);
    update(
      value === document.text && !changedOutside
        ? undefined
        : { text: value, baseHash: draft ? draft.baseHash : document.hash },
    );
  }

  function discard() {
    update(undefined);
    setError(undefined);
    setMode('edit');
  }

  async function save() {
    setBusy(true);
    setError(undefined);
    try {
      // A revisão mostrou a diferença para a versão atual do disco; é ela que será substituída.
      await api.saveInstructions(projectId, document.key, text, document.hash);
      update(undefined);
      setMode('edit');
      setSaved(true);
      onChanged();
    } catch (failure) {
      setError((failure as Error).message);
      if (failure instanceof ApiError && failure.code === 'CHANGED_OUTSIDE') onReload();
    } finally {
      setBusy(false);
    }
  }

  if (mode === 'history') {
    return (
      <InstructionsHistory
        projectId={projectId}
        document={document}
        onClose={() => setMode('edit')}
        onRestored={() => {
          discard();
          setSaved(true);
          onChanged();
        }}
      />
    );
  }

  const warning = changedOutside && (
    <p role="alert" className="border-b bg-selected px-5 py-2.5">
      O arquivo mudou no disco depois que você começou a editar. Salvar substitui a versão do disco
      pela sua; compare antes.
    </p>
  );

  if (mode === 'review') {
    return (
      <>
        {warning}
        <Toolbar>
          <FocusedHeading>
            {document.exists ? 'Alterações em' : 'Novo arquivo'} {document.path}
          </FocusedHeading>
          <Button disabled={busy} onClick={() => setMode('edit')}>
            Voltar
          </Button>
          <Button variant="primary" disabled={busy || !dirty} onClick={() => void save()}>
            Salvar
          </Button>
        </Toolbar>
        {error !== undefined && (
          <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>
        )}
        <div className="overflow-y-auto">
          <DiffView before={document.text} after={text} />
        </div>
      </>
    );
  }

  return (
    <>
      {warning}
      <Toolbar>
        <p role="status" className="mr-auto min-w-0 text-sm text-muted-foreground">
          {document.reason ??
            (dirty
              ? 'Alterações não salvas'
              : saved
                ? 'Salvo. A versão anterior está no histórico.'
                : document.exists
                  ? ''
                  : 'Este arquivo ainda não existe. Escreva para criá-lo.')}
        </p>
        {document.editable && (
          <Button disabled={dirty} onClick={() => setMode('history')}>
            Histórico
          </Button>
        )}
        {dirty && <Button onClick={discard}>Descartar</Button>}
        {document.editable && (
          <Button variant="primary" disabled={!dirty} onClick={() => setMode('review')}>
            Revisar alterações
          </Button>
        )}
      </Toolbar>
      <textarea
        aria-label={`Conteúdo de ${document.path}`}
        value={text}
        autoFocus={returned}
        readOnly={!document.editable}
        spellCheck={false}
        onChange={(event) => edit(event.target.value)}
        className="min-h-0 flex-1 resize-none bg-transparent px-5 py-3 font-mono text-[0.8125rem] leading-[1.6] select-text"
      />
    </>
  );
}

export function Toolbar({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex min-h-[46px] shrink-0 items-center gap-2 border-b px-5 py-2">
      {children}
    </div>
  );
}
