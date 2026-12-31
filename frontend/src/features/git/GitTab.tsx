import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { inputClass, Select } from '@/components/ui/field';
import { Toolbar } from '@/components/ui/toolbar';
import { describeChange } from '@/features/timeline/labels';
import { api, type Commit, type GitStatus, type PendingFile } from '@/lib/api';
import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { ChangedFiles } from './ChangedFiles';
import { CommitDetails, fileRows } from './CommitDetails';

type Section = 'pending' | 'log' | 'branches';

const sections: { id: Section; label: string }[] = [
  { id: 'pending', label: 'Pendências' },
  { id: 'log', label: 'Commits' },
  { id: 'branches', label: 'Branches e remotos' },
];

const PAGE = 50;

/** Consulta ao repositório local. Nada aqui altera o Git nem acessa a rede. */
export function GitTab({ projectId }: { projectId: string }) {
  const [status] = useLoad(`git:${projectId}`, () => api.git(projectId), { refreshOnFocus: true });
  const [section, setSection] = useState<Section>('pending');
  const [commit, setCommit] = useState<string>();
  return (
    <Loaded load={status} waiting="Consultando o Git…">
      {(data) =>
        data.state !== 'OK' ? (
          <p className="px-5 py-4 text-muted-foreground">
            {data.state === 'NOT_REPOSITORY'
              ? 'Este projeto não é um repositório Git.'
              : data.message}
          </p>
        ) : commit !== undefined ? (
          <CommitDetails projectId={projectId} hash={commit} onClose={() => setCommit(undefined)} />
        ) : (
          <>
            <Toolbar>
              <nav aria-label="Git" className="mr-auto flex flex-wrap gap-0.5">
                {sections.map(({ id, label }) => (
                  <button
                    key={id}
                    type="button"
                    aria-current={section === id ? 'page' : undefined}
                    onClick={() => setSection(id)}
                    className={cn(
                      'h-7 rounded-md px-2.5 text-sm whitespace-nowrap transition-colors',
                      section === id ? 'bg-selected font-medium' : 'hover:bg-hover',
                    )}
                  >
                    {label}
                  </button>
                ))}
              </nav>
            </Toolbar>
            <div className="overflow-y-auto pb-6">
              {section === 'pending' && (
                <>
                  <SyncSummary status={data} />
                  <Pending projectId={projectId} status={data} />
                </>
              )}
              {section === 'log' && <Log projectId={projectId} onOpen={setCommit} />}
              {section === 'branches' && <Branches projectId={projectId} onOpen={setCommit} />}
            </div>
          </>
        )
      }
    </Loaded>
  );
}

function SyncSummary({ status }: { status: GitStatus }) {
  const { branch, commit, upstream, ahead, behind, lastFetch } = status;
  const situation =
    upstream === null
      ? 'sem branch remota acompanhada'
      : ahead === 0 && behind === 0
        ? `igual a ${upstream}`
        : [
            ahead > 0 && `${ahead} ${ahead === 1 ? 'commit' : 'commits'} a enviar`,
            behind > 0 && `${behind} a receber de ${upstream}`,
          ]
            .filter(Boolean)
            .join(' e ');
  return (
    <div className="px-5 py-4">
      <p>
        <span className="font-medium">
          {branch ?? (commit ? `Sem branch, em ${commit.slice(0, 7)}` : 'Sem commits')}
        </span>
        , {situation}
      </p>
      {upstream !== null && (
        <p className="text-sm text-muted-foreground">
          Conforme o último fetch
          {lastFetch === null ? ' ou envio deste computador' : `, em ${formatDateTime(lastFetch)}`}.
          O aplicativo não consulta a rede.
        </p>
      )}
    </div>
  );
}

const pendingGroups: { kind: PendingFile['kind']; title: string; label: string }[] = [
  { kind: 'CONFLICT', title: 'Em conflito', label: 'conflito' },
  { kind: 'MODIFIED', title: 'Modificados', label: 'modificado' },
  { kind: 'ADDED', title: 'Adicionados', label: 'adicionado' },
  { kind: 'DELETED', title: 'Removidos', label: 'removido' },
  { kind: 'UNTRACKED', title: 'Não rastreados', label: 'não rastreado' },
];

function Pending({ projectId, status }: { projectId: string; status: GitStatus }) {
  if (status.changes === 0) {
    return <p className="px-5 text-muted-foreground">Nenhuma alteração pendente.</p>;
  }
  return (
    <>
      {pendingGroups.map(({ kind, title, label }) => {
        const files = status.files.filter((file) => file.kind === kind);
        return (
          files.length > 0 && (
            <section key={kind} aria-label={title} className="mt-2 mb-5">
              <h3 className="px-5 pb-1.5 font-medium">
                {title}{' '}
                <span className="font-normal text-muted-foreground tabular-nums">
                  {files.length}
                </span>
              </h3>
              <ChangedFiles
                id={`pending:${status.commit}`}
                files={files.map(({ path, staged }) => ({
                  path,
                  label: staged ? `${label}, preparado` : label,
                  removed: kind === 'DELETED',
                  load: () =>
                    api.gitFile(projectId, {
                      from: kind === 'UNTRACKED' || kind === 'ADDED' ? null : status.commit,
                      to: null,
                      path,
                    }),
                }))}
              />
            </section>
          )
        );
      })}
      {status.changes > status.files.length && (
        <p className="px-5 text-sm text-muted-foreground">
          Mostrando {status.files.length} de {status.changes} arquivos.
        </p>
      )}
    </>
  );
}

function Log({ projectId, onOpen }: { projectId: string; onOpen: (hash: string) => void }) {
  const [overview] = useLoad(`overview:${projectId}`, () => api.gitOverview(projectId));
  const [branch, setBranch] = useState('');
  const [path, setPath] = useState('');
  const [limit, setLimit] = useState(PAGE);
  const [picked, setPicked] = useState<string[]>([]);
  const [comparing, setComparing] = useState(false);
  const [commits] = useLoad(`log:${projectId}:${branch}:${path}:${limit}`, () =>
    // Um a mais revela se há outra página.
    api.gitLog(projectId, {
      limit: limit + 1,
      ...(branch && { branch }),
      ...(path && { path }),
    }),
  );
  const unpushed = new Set(
    overview.status === 'ready' ? overview.data.unpushed.map(({ hash }) => hash) : [],
  );

  if (comparing && picked.length === 2) {
    return (
      <Comparison
        projectId={projectId}
        // A lista vem do mais novo para o mais antigo: o segundo é o ponto de partida.
        versions={
          commits.status === 'ready'
            ? commits.data.filter(({ hash }) => picked.includes(hash)).reverse()
            : []
        }
        onClose={() => setComparing(false)}
      />
    );
  }

  return (
    <>
      <div className="flex flex-wrap items-center gap-2 px-5 py-3">
        <Select
          aria-label="Branch"
          value={branch}
          onChange={(event) => setBranch(event.target.value)}
          className="w-[200px]"
        >
          <option value="">Posição atual</option>
          {overview.status === 'ready' &&
            overview.data.branches.map(({ name }) => <option key={name}>{name}</option>)}
        </Select>
        <form
          role="search"
          onSubmit={(event) => {
            event.preventDefault();
            setPath(String(new FormData(event.currentTarget).get('path')).trim());
          }}
        >
          <input
            name="path"
            type="search"
            spellCheck={false}
            aria-label="Arquivo ou pasta, e Enter"
            placeholder="Arquivo ou pasta, e Enter"
            className={cn(inputClass, 'w-[220px]')}
          />
        </form>
        <Button disabled={picked.length !== 2} onClick={() => setComparing(true)}>
          {picked.length === 2 ? 'Comparar os dois' : 'Marque dois para comparar'}
        </Button>
      </div>
      <Loaded load={commits} waiting="Lendo os commits…">
        {(items) => (
          <>
            {items.length === 0 && (
              <p className="px-5 text-muted-foreground">
                {path ? 'Nenhum commit para este caminho.' : 'Ainda não há commits.'}
              </p>
            )}
            <ul className="border-t empty:border-0">
              {items.slice(0, limit).map((commit) => (
                <li key={commit.hash} className="flex items-center gap-2 border-b pl-5">
                  <input
                    type="checkbox"
                    aria-label={`Comparar ${commit.subject}`}
                    className="size-4 shrink-0 accent-primary"
                    checked={picked.includes(commit.hash)}
                    disabled={picked.length === 2 && !picked.includes(commit.hash)}
                    onChange={() =>
                      setPicked((current) =>
                        current.includes(commit.hash)
                          ? current.filter((hash) => hash !== commit.hash)
                          : [...current, commit.hash],
                      )
                    }
                  />
                  <CommitRow
                    commit={commit}
                    unpushed={unpushed.has(commit.hash)}
                    onOpen={() => onOpen(commit.hash)}
                  />
                </li>
              ))}
            </ul>
            {items.length > limit && (
              <Button className="mx-5 mt-3" onClick={() => setLimit(Math.min(limit + PAGE, 199))}>
                Mostrar mais
              </Button>
            )}
          </>
        )}
      </Loaded>
    </>
  );
}

function CommitRow({
  commit: { hash, subject, author, date },
  unpushed,
  onOpen,
}: {
  commit: Commit;
  unpushed: boolean;
  onOpen: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onOpen}
      className="min-w-0 flex-1 py-1.5 pr-5 pl-1 text-left transition-colors hover:bg-hover"
    >
      <span className="block truncate">{subject}</span>
      <span className="block truncate text-sm text-muted-foreground tabular-nums">
        {author}, {formatDateTime(date)},{' '}
        <span className="font-mono text-xs">{hash.slice(0, 7)}</span>
        {unpushed && <span className="text-primary">, não enviado</span>}
      </span>
    </button>
  );
}

function Comparison({
  projectId,
  versions: [from, to],
  onClose,
}: {
  projectId: string;
  versions: Commit[];
  onClose: () => void;
}) {
  const [files] = useLoad(`compare:${from?.hash}:${to?.hash}`, () =>
    from && to ? api.gitCompare(projectId, from.hash, to.hash) : Promise.resolve([]),
  );
  const [environment] = useLoad(`environment:${from?.hash}:${to?.hash}`, () =>
    from && to ? api.compareEnvironment(projectId, from.hash, to.hash) : Promise.resolve([]),
  );
  if (!from || !to) return <ErrorMessage className="px-5 py-4">Marque dois commits.</ErrorMessage>;
  return (
    <>
      <div className="flex items-start gap-3 px-5 py-3">
        <div className="mr-auto min-w-0">
          <p className="truncate">De: {from.subject}</p>
          <p className="truncate">Para: {to.subject}</p>
        </div>
        <Button autoFocus onClick={onClose}>
          Voltar aos commits
        </Button>
      </div>
      {environment.status === 'ready' && environment.data.length > 0 && (
        <section aria-label="No ambiente de IA" className="px-5 pb-4">
          <h3 className="font-medium">No ambiente de IA</h3>
          <ul>
            {environment.data.map((change, index) => (
              <li key={index} className="text-sm">
                {describeChange(change)}
                {change.details.length > 0 && (
                  <span className="break-words text-muted-foreground">
                    : {change.details.join(', ')}
                  </span>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}
      <Loaded load={files} waiting="Comparando…">
        {(items) =>
          items.length === 0 ? (
            <p className="px-5 text-muted-foreground">As duas versões são iguais neste projeto.</p>
          ) : (
            <ChangedFiles
              id={`${from.hash}:${to.hash}`}
              files={fileRows(projectId, items, from.hash, to.hash)}
            />
          )
        }
      </Loaded>
    </>
  );
}

function Branches({ projectId, onOpen }: { projectId: string; onOpen: (hash: string) => void }) {
  const [overview] = useLoad(`overview:${projectId}`, () => api.gitOverview(projectId), {
    refreshOnFocus: true,
  });
  return (
    <Loaded load={overview} waiting="Lendo as branches…">
      {({ branches, remotes, unpushed }) => (
        <>
          <section aria-label="Remotos" className="px-5 py-4">
            <h3 className="font-medium">Remotos</h3>
            {remotes.length === 0 ? (
              <p className="text-muted-foreground">Nenhum repositório remoto configurado.</p>
            ) : (
              <dl className="mt-1 grid grid-cols-[100px_1fr] gap-y-1">
                {remotes.map(({ name, url }) => (
                  <div key={name} className="contents">
                    <dt className="text-muted-foreground">{name}</dt>
                    <dd className="font-mono text-xs break-all select-text">{url}</dd>
                  </div>
                ))}
              </dl>
            )}
          </section>
          {unpushed.length > 0 && (
            <section aria-label="Não enviados" className="mb-5">
              <h3 className="px-5 pb-1.5 font-medium">Commits não enviados</h3>
              <ul className="border-t">
                {unpushed.map((commit) => (
                  <li key={commit.hash} className="flex border-b pl-4">
                    <CommitRow commit={commit} unpushed onOpen={() => onOpen(commit.hash)} />
                  </li>
                ))}
              </ul>
            </section>
          )}
          {[
            { title: 'Branches locais', items: branches.filter(({ remote }) => !remote) },
            { title: 'Branches remotas', items: branches.filter(({ remote }) => remote) },
          ].map(
            ({ title, items }) =>
              items.length > 0 && (
                <section key={title} aria-label={title} className="mb-5">
                  <h3 className="px-5 pb-1.5 font-medium">{title}</h3>
                  <ul className="border-t">
                    {items.map(({ name, current, upstream, date, commit }) => (
                      <li key={name} className="border-b">
                        <button
                          type="button"
                          onClick={() => onOpen(commit)}
                          className="flex min-h-[31px] w-full items-center gap-3 px-5 text-left transition-colors hover:bg-hover"
                        >
                          <span className={cn('truncate', current && 'font-medium')}>{name}</span>
                          <span className="ml-auto shrink-0 text-sm text-muted-foreground tabular-nums">
                            {[
                              current && 'atual',
                              upstream && `acompanha ${upstream}`,
                              date && formatDateTime(date),
                            ]
                              .filter(Boolean)
                              .join(', ')}
                          </span>
                        </button>
                      </li>
                    ))}
                  </ul>
                </section>
              ),
          )}
        </>
      )}
    </Loaded>
  );
}
