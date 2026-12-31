import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import {
  api,
  ApiError,
  type ChangePreview,
  type ResourceDetails as Details,
  type SkillUpdate,
  type Target,
} from '@/lib/api';
import type { ResourceRef } from '@/lib/desktop';
import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { ChangeReview } from './ChangeReview';
import { Contents } from './Contents';
import { kinds } from './kinds';
import { ResourceEditor } from './ResourceEditor';
import { TargetPicker } from './TargetPicker';

const keyOf = ({ kind, scope, projectId, path }: ResourceRef) =>
  [kind, scope, projectId, path].join(':');

/** Tudo sobre um recurso instalado: conteúdo, origem, versões e o que dá para fazer com ele. */
export function ResourceDetails({
  resource,
  heading,
  note,
  onClose,
  onChanged,
}: {
  resource: ResourceRef;
  /** Quando o nome já está visível em volta, algo mais útil, como o projeto. */
  heading?: string;
  /** Situação no contexto de quem abriu, como "Projeto, em vigor". */
  note?: string;
  onClose?: () => void;
  /** `removed` indica que o recurso não existe mais. */
  onChanged: (removed: boolean) => void;
}) {
  const key = keyOf(resource);
  const [details, reload] = useLoad(`resource:${key}`, () => api.resourceDetails(resource), {
    refreshOnFocus: true,
  });
  const [mode, setMode] = useState<'view' | 'edit' | 'copy' | 'versions'>('view');
  const [review, setReview] = useState<{ preview: ChangePreview; removes: boolean }>();
  const [error, setError] = useState<string>();
  const info = kinds[resource.kind];
  const writable = resource.scope !== 'MANAGED';

  async function prepare(step: () => Promise<ChangePreview>, removes = false) {
    setError(undefined);
    try {
      setReview({ preview: await step(), removes });
    } catch (failure) {
      setError(explain(failure as Error));
    }
  }

  async function exportCopy() {
    setError(undefined);
    const result = await window.desktop.exportResource({
      kind: resource.kind,
      scope: resource.scope,
      projectId: resource.projectId,
      path: resource.path,
    });
    if (result.status === 'rejected') setError(result.message);
  }

  if (review) {
    return (
      <ChangeReview
        preview={review.preview}
        onCancel={() => setReview(undefined)}
        onApplied={() => {
          setReview(undefined);
          setMode('view');
          if (!review.removes) reload();
          onChanged(review.removes);
        }}
      />
    );
  }

  return (
    <Loaded load={details} waiting="Lendo…">
      {(data) => {
        if (mode === 'edit') {
          return (
            <ResourceEditor
              resource={resource}
              files={data.files}
              onClose={() => setMode('view')}
              onSaved={() => {
                reload();
                onChanged(false);
              }}
            />
          );
        }
        if (mode === 'copy') {
          return (
            <CopyPanel
              resource={resource}
              name={data.name}
              error={error}
              onClose={() => setMode('view')}
              onPrepare={(target, replace) =>
                void prepare(() => api.planCopy(resource, target, replace))
              }
            />
          );
        }
        if (mode === 'versions') {
          return (
            <VersionsPanel
              resource={resource}
              error={error}
              onClose={() => setMode('view')}
              onRestore={(operationId) =>
                void prepare(() => api.planRestore(resource, operationId))
              }
            />
          );
        }
        return (
          <>
            <Toolbar>
              <FocusedHeading>{heading ?? data.name}</FocusedHeading>
              {onClose && <Button onClick={onClose}>Voltar</Button>}
              {writable && resource.kind !== 'COMMAND' && data.complete && (
                <Button variant="primary" onClick={() => setMode('edit')}>
                  Editar
                </Button>
              )}
            </Toolbar>
            {error !== undefined && (
              <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>
            )}
            <div className="@container overflow-y-auto pb-6">
              <div className="px-5 pt-4">
                {data.description !== null && (
                  <p className="max-w-[75ch] select-text">{data.description}</p>
                )}
                {note !== undefined && <p className="mt-1 text-sm text-muted-foreground">{note}</p>}
                {data.complete && (
                  <div className="mt-3 flex flex-wrap gap-2">
                    {resource.kind !== 'COMMAND' && (
                      <Button onClick={() => setMode('copy')}>Copiar para…</Button>
                    )}
                    <Button onClick={() => void exportCopy()}>Exportar…</Button>
                    {writable && <Button onClick={() => setMode('versions')}>Versões</Button>}
                    {writable && (
                      <Button
                        variant="destructive"
                        onClick={() => void prepare(() => api.planRemove(resource), true)}
                      >
                        Remover…
                      </Button>
                    )}
                  </div>
                )}
              </div>
              {data.origin && (
                <Origin
                  key={data.origin.commit}
                  resource={resource}
                  origin={data.origin}
                  onUpdate={() => void prepare(() => api.planUpdate(resource))}
                />
              )}
              <Contents
                files={data.files}
                findings={data.findings}
                complete={data.complete}
                // A versão entra na chave para reler os arquivos depois de uma alteração.
                sourceKey={`${key}:${data.files.map(({ size }) => size).join()}:${data.origin?.commit}`}
                loadFile={(path) => api.resourceFile(resource, path)}
              />
              {!data.complete && data.files.length <= 1 && (
                <p className="px-5 pt-4 text-muted-foreground">
                  Este {info.singular} não pode ser alterado pelo aplicativo.
                </p>
              )}
            </div>
          </>
        );
      }}
    </Loaded>
  );
}

function explain(error: Error): string {
  return error instanceof ApiError && error.code === 'PERSONAL_READ_ONLY'
    ? `${error.message} Dê a permissão em Pastas, Configuração pessoal.`
    : error.message;
}

/** Endereço no GitHub, situação dos arquivos e procura por uma versão nova. */
function Origin({
  resource,
  origin,
  onUpdate,
}: {
  resource: ResourceRef;
  origin: NonNullable<Details['origin']>;
  onUpdate: () => void;
}) {
  const [update, setUpdate] = useState<SkillUpdate>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  async function check() {
    setBusy(true);
    setError(undefined);
    try {
      setUpdate(await api.checkUpdate(resource));
    } catch (failure) {
      setError((failure as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-label="Origem" className="mt-5 px-5">
      <h4 className="font-medium">Origem</h4>
      <p className="font-mono text-xs break-all select-text">{origin.url}</p>
      <p className="text-sm text-muted-foreground">
        Instalada em {formatDateTime(origin.installedAt)}.{' '}
        {origin.modified
          ? 'Os arquivos foram alterados depois da instalação.'
          : 'Os arquivos são iguais aos do commit.'}
      </p>
      <div role="status">
        {update?.state === 'UP_TO_DATE' && (
          <p className="mt-2">Nenhuma mudança na origem desde a instalação.</p>
        )}
        {update?.state === 'REMOVED_UPSTREAM' && (
          <p className="mt-2">
            Esta Skill não existe mais na origem. A sua cópia continua funcionando.
          </p>
        )}
        {update?.state === 'AVAILABLE' && (
          <div className="mt-2">
            <p className="font-medium">Há uma versão nova.</p>
            <ChangedFiles label="Mudou na origem" files={update.remoteChanges} />
            <ChangedFiles label="Você alterou" files={update.localChanges} />
          </div>
        )}
      </div>
      {error !== undefined && <ErrorMessage className="mt-2">{error}</ErrorMessage>}
      <div className="mt-2.5 flex flex-wrap gap-2">
        {update?.state === 'AVAILABLE' ? (
          <Button variant="primary" onClick={onUpdate}>
            Ver diferenças e atualizar
          </Button>
        ) : (
          <Button disabled={busy} onClick={() => void check()}>
            {busy ? 'Consultando…' : 'Procurar atualização'}
          </Button>
        )}
        <Button onClick={() => void window.desktop.openGitHub(origin.url)}>Ver no GitHub</Button>
      </div>
    </section>
  );
}

function ChangedFiles({ label, files }: { label: string; files: string[] }) {
  if (files.length === 0) return null;
  return (
    <p className="text-sm text-muted-foreground">
      {label}: <span className="font-mono text-xs">{files.join(', ')}</span>
    </p>
  );
}

function CopyPanel({
  resource,
  name,
  error,
  onClose,
  onPrepare,
}: {
  resource: ResourceRef;
  name: string;
  error: string | undefined;
  onClose: () => void;
  onPrepare: (target: Target, replace: boolean) => void;
}) {
  const [target, setTarget] = useState<Target>();
  const [replace, setReplace] = useState(false);
  return (
    <>
      <Toolbar>
        <FocusedHeading>Copiar {name}</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
      </Toolbar>
      <div className="max-w-[420px] space-y-4 px-5 py-4">
        <TargetPicker label="Destino" value={target} exclude={resource} onChange={setTarget} />
        <label className="flex items-start gap-2.5">
          <input
            type="checkbox"
            className="mt-0.5 size-4 accent-primary"
            checked={replace}
            onChange={(event) => setReplace(event.target.checked)}
          />
          Se já existir no destino, substituir
        </label>
        {error !== undefined && <ErrorMessage>{error}</ErrorMessage>}
        <Button
          variant="primary"
          disabled={!target}
          onClick={() => target && onPrepare(target, replace)}
        >
          Revisar cópia
        </Button>
      </div>
    </>
  );
}

function VersionsPanel({
  resource,
  error,
  onClose,
  onRestore,
}: {
  resource: ResourceRef;
  error: string | undefined;
  onClose: () => void;
  onRestore: (operationId: string) => void;
}) {
  const [versions] = useLoad(`versions:${keyOf(resource)}`, () => api.resourceVersions(resource));
  return (
    <>
      <Toolbar>
        <FocusedHeading>Versões anteriores</FocusedHeading>
        <Button onClick={onClose}>Voltar</Button>
      </Toolbar>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      <Loaded load={versions} waiting="Lendo as versões…">
        {(items) =>
          items.length === 0 ? (
            <p className="px-5 py-4 text-muted-foreground">
              O aplicativo ainda não alterou este recurso. As versões aparecem aqui a cada mudança
              feita por ele.
            </p>
          ) : (
            <ul className="overflow-y-auto">
              {items.map(({ operationId, title, createdAt }) => (
                <li key={operationId} className="flex items-center gap-3 border-b px-5 py-2">
                  <div className="min-w-0">
                    <p className="truncate">Antes de: {title}</p>
                    <p className="text-sm text-muted-foreground tabular-nums">
                      {formatDateTime(createdAt)}
                    </p>
                  </div>
                  <Button className="ml-auto" onClick={() => onRestore(operationId)}>
                    Comparar e restaurar
                  </Button>
                </li>
              ))}
            </ul>
          )
        }
      </Loaded>
    </>
  );
}
