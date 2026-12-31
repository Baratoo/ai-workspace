import { useEffect, useRef, useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { Field, inputClass } from '@/components/ui/field';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { getDraft, setDraft, type Draft } from '@/lib/drafts';
import {
  api,
  type ChangePreview,
  type FileContent,
  type FileEntry,
  type HeaderValue,
} from '@/lib/api';
import type { ResourceRef } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { ChangeReview } from './ChangeReview';
import { HeaderFields } from './HeaderFields';
import { kinds } from './kinds';

const entryOf = ({ kind, path }: ResourceRef) =>
  kind === 'SKILL' ? 'SKILL.md' : path.slice(path.lastIndexOf('/') + 1);

const keyOf = (ref: ResourceRef, file: string) =>
  [ref.kind, ref.scope, ref.projectId, ref.path, file].join(':');

/** Edita um recurso existente, arquivo a arquivo. */
export function ResourceEditor({
  resource,
  files,
  onClose,
  onSaved,
}: {
  resource: ResourceRef;
  files: FileEntry[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const [file, setFile] = useState(entryOf(resource));
  const [adding, setAdding] = useState(false);
  const known = files.some(({ path }) => path === file);
  const [content, reload] = useLoad(
    keyOf(resource, file),
    () =>
      known
        ? api.resourceFile(resource, file)
        : Promise.resolve<FileContent>({ text: '', hash: null, problem: null }),
    { refreshOnFocus: true },
  );

  return (
    <>
      {resource.kind === 'SKILL' && (
        <nav
          aria-label="Arquivos da Skill"
          className="flex shrink-0 flex-wrap gap-1 border-b px-4 py-1.5"
        >
          {[
            ...files.filter(({ readable }) => readable).map(({ path }) => path),
            ...(known ? [] : [file]),
          ].map((path) => (
            <button
              key={path}
              type="button"
              aria-current={path === file || undefined}
              onClick={() => setFile(path)}
              className={cn(
                'h-[26px] rounded-md px-2 font-mono text-xs transition-colors',
                path === file ? 'bg-selected' : 'hover:bg-hover',
              )}
            >
              {path}
            </button>
          ))}
          {adding ? (
            <NewFile
              onCancel={() => setAdding(false)}
              onCreate={(path) => {
                setAdding(false);
                setFile(path);
              }}
            />
          ) : (
            <button
              type="button"
              onClick={() => setAdding(true)}
              className="h-[26px] rounded-md px-2 text-sm text-muted-foreground transition-colors hover:bg-hover"
            >
              Novo arquivo…
            </button>
          )}
        </nav>
      )}
      <Loaded load={content} waiting="Abrindo o arquivo…">
        {(data) => (
          <TextEditor
            key={file}
            title={`Editar ${file}`}
            draftKey={keyOf(resource, file)}
            content={data}
            isEntry={file === entryOf(resource)}
            kind={resource.kind}
            onClose={onClose}
            onReload={reload}
            onDelete={
              known && file !== entryOf(resource)
                ? () => api.planDeleteFile(resource, file, data.hash ?? '')
                : undefined
            }
            plan={(text) => api.planSave(resource, file, text, data.hash)}
            onSaved={() => {
              onSaved();
              reload();
            }}
            onDeleted={() => {
              setFile(entryOf(resource));
              onSaved();
            }}
          />
        )}
      </Loaded>
    </>
  );
}

function NewFile({
  onCreate,
  onCancel,
}: {
  onCreate: (path: string) => void;
  onCancel: () => void;
}) {
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        const path = String(new FormData(event.currentTarget).get('path')).trim();
        if (path) onCreate(path);
      }}
    >
      <input
        name="path"
        autoFocus
        aria-label="Caminho do novo arquivo"
        placeholder="references/exemplos.md"
        onKeyDown={(event) => event.key === 'Escape' && onCancel()}
        className="h-[26px] w-[220px] rounded-md border bg-background px-2 font-mono text-xs"
      />
    </form>
  );
}

/** Cria um recurso a partir de um modelo mínimo. */
export function ResourceCreator({
  target,
  onClose,
  onCreated,
}: {
  target: Omit<ResourceRef, 'path'>;
  onClose: () => void;
  onCreated: (ref: ResourceRef) => void;
}) {
  const info = kinds[target.kind];
  const [name, setName] = useState('');
  const [started, setStarted] = useState<string>();

  if (started === undefined) {
    return (
      <>
        <Toolbar>
          <FocusedHeading>{info.create}</FocusedHeading>
          <Button onClick={onClose}>Cancelar</Button>
        </Toolbar>
        <form
          className="max-w-[420px] px-5 py-4"
          onSubmit={(event) => {
            event.preventDefault();
            setStarted(name.trim());
          }}
        >
          <Field label="Nome" hint={info.nameHint}>
            {(ids) => (
              <input
                {...ids}
                autoFocus
                spellCheck={false}
                placeholder={info.namePlaceholder}
                value={name}
                onChange={(event) => setName(event.target.value)}
                className={inputClass}
              />
            )}
          </Field>
          <Button type="submit" variant="primary" className="mt-4" disabled={name.trim() === ''}>
            Continuar
          </Button>
        </form>
      </>
    );
  }

  const ref: ResourceRef = {
    ...target,
    path: target.kind === 'SKILL' ? started : `${started}.md`,
  };
  return (
    <TextEditor
      title={`${info.create}: ${started}`}
      draftKey={keyOf(ref, 'novo')}
      content={{ text: '', hash: null, problem: null }}
      initialText={info.template(started.slice(started.lastIndexOf('/') + 1))}
      isEntry
      kind={target.kind}
      onClose={() => setStarted(undefined)}
      onReload={() => undefined}
      plan={(text) => api.planCreate(ref, text)}
      onSaved={() => onCreated(ref)}
    />
  );
}

function TextEditor({
  title,
  draftKey,
  content,
  initialText,
  isEntry,
  kind,
  plan,
  onClose,
  onReload,
  onSaved,
  onDelete,
  onDeleted,
}: {
  title: string;
  draftKey: string;
  content: FileContent;
  /** Em um arquivo novo, o texto de partida, que já conta como alteração. */
  initialText?: string;
  isEntry: boolean;
  kind: ResourceRef['kind'];
  plan: (text: string) => Promise<ChangePreview>;
  onClose: () => void;
  onReload: () => void;
  onSaved: () => void;
  onDelete?: (() => Promise<ChangePreview>) | undefined;
  onDeleted?: () => void;
}) {
  const saved = content.text ?? '';
  const [draft, setLocalDraft] = useState<Draft | undefined>(
    () =>
      getDraft(draftKey) ??
      (initialText === undefined ? undefined : { text: initialText, baseHash: null }),
  );
  const [mode, setMode] = useState<'fields' | 'text'>(isEntry ? 'fields' : 'text');
  const [review, setReview] = useState<{ preview: ChangePreview; deleting: boolean }>();
  const [error, setError] = useState<string>();
  const [header, setHeader] = useState<{ text: string; fields: Record<string, unknown> }>();

  // Cada campo passa pelo backend. As edições entram em fila, sempre sobre o texto mais novo, e a
  // revisão espera por elas: sem isso, revisar logo após digitar perderia a última edição.
  const latest = useRef(draft?.text);
  const pending = useRef(Promise.resolve(true));
  const [typing, setTyping] = useState(false);

  const text = draft?.text ?? saved;
  const dirty = draft !== undefined && (initialText !== undefined || draft.text !== saved);
  const changedOutside = initialText === undefined && dirty && draft.baseHash !== content.hash;
  const schema = kinds[kind].fields;
  const showFields = isEntry && schema.length > 0 && content.problem === null;

  // O formulário reflete o texto; quem interpreta o YAML é o backend, com as regras de gravação.
  useEffect(() => {
    if (!showFields || mode !== 'fields' || header?.text === text) return;
    let current = true;
    api.editHeader(text, {}).then(
      ({ fields, valid }) => {
        if (!current) return;
        if (valid) setHeader({ text, fields });
        else {
          setMode('text');
          setError('O cabeçalho YAML está inválido. Corrija pelo texto.');
        }
      },
      (failure: Error) => current && setError(failure.message),
    );
    return () => {
      current = false;
    };
  }, [showFields, mode, header?.text, text]);

  function update(next: Draft | undefined) {
    latest.current = next?.text;
    setLocalDraft(next);
    setDraft(draftKey, next);
  }

  function edit(value: string) {
    update(
      value === saved && initialText === undefined && !changedOutside
        ? undefined
        : { text: value, baseHash: draft ? draft.baseHash : content.hash },
    );
  }

  function editField(key: string, value: HeaderValue) {
    pending.current = pending.current.then(async () => {
      setError(undefined);
      try {
        const edited = await api.editHeader(latest.current ?? saved, { [key]: value });
        setHeader({ text: edited.text, fields: edited.fields });
        edit(edited.text);
        return true;
      } catch (failure) {
        setError((failure as Error).message);
        return false;
      }
    });
  }

  async function prepare(step: () => Promise<ChangePreview>, deleting = false) {
    const applied = await pending.current;
    pending.current = Promise.resolve(true);
    // O erro do campo já está na tela; revisar sem ele esconderia que a edição não entrou.
    if (!applied) return;
    setTyping(false);
    setError(undefined);
    try {
      setReview({ preview: await step(), deleting });
    } catch (failure) {
      setError((failure as Error).message);
      onReload();
    }
  }

  if (review) {
    return (
      <ChangeReview
        preview={review.preview}
        onCancel={() => setReview(undefined)}
        onApplied={() => {
          update(undefined);
          setReview(undefined);
          if (review.deleting) onDeleted?.();
          else onSaved();
        }}
      />
    );
  }

  return (
    <div className="@container flex min-h-0 flex-1 flex-col">
      <Toolbar>
        <FocusedHeading>{title}</FocusedHeading>
        {showFields && (
          <div role="group" aria-label="Forma de editar" className="flex rounded-md border">
            {(['fields', 'text'] as const).map((option) => (
              <button
                key={option}
                type="button"
                aria-pressed={mode === option}
                onClick={() => {
                  setError(undefined);
                  setMode(option);
                }}
                className={cn(
                  'h-7 px-2.5 text-sm transition-colors first:rounded-l-md last:rounded-r-md',
                  mode === option ? 'bg-selected font-medium' : 'hover:bg-hover',
                )}
              >
                {option === 'fields' ? 'Campos' : 'Texto'}
              </button>
            ))}
          </div>
        )}
        {onDelete && <Button onClick={() => void prepare(onDelete, true)}>Apagar arquivo</Button>}
        <Button
          onClick={() => {
            if (initialText !== undefined) update(undefined);
            onClose();
          }}
        >
          Fechar
        </Button>
        {dirty && initialText === undefined && (
          <Button onClick={() => update(undefined)}>Descartar</Button>
        )}
        {content.problem === null && (
          <Button
            variant="primary"
            disabled={!dirty && !typing}
            onClick={() => void prepare(() => plan(latest.current ?? saved))}
          >
            Revisar alterações
          </Button>
        )}
      </Toolbar>
      {content.problem !== null && (
        <p className="border-b px-5 py-2.5 text-muted-foreground">
          Somente leitura. {content.problem}
        </p>
      )}
      {changedOutside && (
        <p role="alert" className="border-b bg-selected px-5 py-2.5">
          O arquivo mudou no disco depois que você começou a editar. A revisão compara com a versão
          atual do disco, que será substituída.
        </p>
      )}
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      {showFields && mode === 'fields' ? (
        <div className="overflow-y-auto" onInput={() => setTyping(true)}>
          {header && (
            <HeaderFields
              fields={header.fields}
              schema={schema}
              disabled={false}
              onChange={editField}
            />
          )}
          <p className="px-5 pb-4 text-sm text-muted-foreground">
            As instruções ficam em Texto, abaixo do cabeçalho.
          </p>
        </div>
      ) : (
        <textarea
          aria-label="Conteúdo do arquivo"
          value={text}
          readOnly={content.problem !== null}
          spellCheck={false}
          onChange={(event) => edit(event.target.value)}
          className="min-h-0 flex-1 resize-none bg-transparent px-5 py-3 font-mono text-[0.8125rem] leading-[1.6] select-text"
        />
      )}
    </div>
  );
}
