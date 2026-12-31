import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { Select } from '@/components/ui/field';
import { ChangedFiles } from '@/features/git/ChangedFiles';
import { FileDiff } from '@/features/git/FileDiff';
import { ChangeReview } from '@/features/resources/ChangeReview';
import {
  api,
  type AiChangeKind,
  type ChangePreview,
  type Timeline,
  type TimelineEntry,
} from '@/lib/api';
import { formatDay, formatTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { describeChange, kindLabels } from './labels';

const periods = [
  { id: 7, label: 'Últimos 7 dias' },
  { id: 30, label: 'Últimos 30 dias' },
  { id: 365, label: 'Último ano' },
  { id: 0, label: 'Todo o período' },
];

const keyOf = (entry: TimelineEntry) =>
  `${entry.projectId}:${entry.commit ?? entry.operationId ?? entry.localId}`;

/** Commits, operações do aplicativo e mudanças locais, do mais novo para o mais antigo. */
export function TimelineList({
  projectId,
  onOpenCommit,
}: {
  /** Sem projeto, junta todos e a configuração pessoal. */
  projectId?: string;
  onOpenCommit: (projectId: string, hash: string) => void;
}) {
  const [kind, setKind] = useState<AiChangeKind | ''>('');
  const [days, setDays] = useState(30);
  const [code, setCode] = useState(false);
  const [older, setOlder] = useState<{ key: string; pages: Timeline[] }>();
  const [review, setReview] = useState<ChangePreview>();
  const [error, setError] = useState<string>();
  const [now] = useState(() => Date.now());

  const filter = {
    ...(projectId !== undefined && { projectId }),
    ...(kind && { kinds: [kind] }),
    ...(days > 0 && { from: new Date(now - days * 86_400_000).toISOString() }),
    code: code && kind === '',
  };
  const key = JSON.stringify(filter);
  const [first, reload] = useLoad(`timeline:${key}`, () => api.timeline(filter), {
    refreshOnFocus: true,
  });
  const pages = older?.key === key ? older.pages : [];

  async function loadMore(last: TimelineEntry) {
    setError(undefined);
    try {
      // Um segundo a mais, porque vários itens podem ter a mesma data; os repetidos saem abaixo.
      const before = new Date(Date.parse(last.at) + 1000).toISOString();
      setOlder({ key, pages: [...pages, await api.timeline({ ...filter, before })] });
    } catch (failure) {
      setError((failure as Error).message);
    }
  }

  async function undo(operationId: string) {
    setError(undefined);
    try {
      setReview(await api.planUndo(operationId));
    } catch (failure) {
      setError((failure as Error).message);
    }
  }

  if (review) {
    return (
      <ChangeReview
        preview={review}
        onCancel={() => setReview(undefined)}
        onApplied={() => {
          setReview(undefined);
          setOlder(undefined);
          reload();
        }}
      />
    );
  }

  return (
    <>
      <div className="flex shrink-0 flex-wrap items-center gap-2 border-b px-5 py-2">
        <Select
          aria-label="Tipo de alteração"
          value={kind}
          onChange={(event) => setKind(event.target.value as AiChangeKind | '')}
          className="w-[170px]"
        >
          <option value="">Todos os tipos</option>
          {Object.entries(kindLabels).map(([id, label]) => (
            <option key={id} value={id}>
              {label}
            </option>
          ))}
        </Select>
        <Select
          aria-label="Período"
          value={days}
          onChange={(event) => setDays(Number(event.target.value))}
          className="w-[150px]"
        >
          {periods.map(({ id, label }) => (
            <option key={id} value={id}>
              {label}
            </option>
          ))}
        </Select>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="size-4 accent-primary"
            checked={code && kind === ''}
            disabled={kind !== ''}
            onChange={(event) => setCode(event.target.checked)}
          />
          Incluir commits de código
        </label>
      </div>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      <Loaded load={first} waiting="Montando a linha do tempo…">
        {(data) => {
          const all = [data, ...pages];
          const entries = unique(all.flatMap((page) => page.entries));
          const last = entries.at(-1);
          // Na tela geral vem logo abaixo do título; no projeto, abaixo do nome dele.
          const Day = projectId === undefined ? 'h2' : 'h3';
          return (
            <div className="overflow-y-auto pb-6">
              {data.problems.map((problem) => (
                <p key={problem} className="border-b px-5 py-2 text-sm text-muted-foreground">
                  {problem}
                </p>
              ))}
              {entries.length === 0 && (
                <p className="max-w-[70ch] px-5 py-4 text-muted-foreground">
                  Nada neste período. Mudanças versionadas vêm do Git; as demais são registradas a
                  partir da primeira vez que você abre esta tela.
                </p>
              )}
              {byDay(entries).map(([day, items]) => (
                <section key={day} aria-label={day}>
                  <Day className="border-b bg-rail px-5 py-1.5 text-sm font-medium">{day}</Day>
                  <ul>
                    {items.map((entry) => (
                      <Entry
                        key={keyOf(entry)}
                        entry={entry}
                        showProject={projectId === undefined}
                        onOpenCommit={onOpenCommit}
                        onUndo={(id) => void undo(id)}
                      />
                    ))}
                  </ul>
                </section>
              ))}
              {last && all.at(-1)!.more && (
                <Button className="mx-5 mt-3" onClick={() => void loadMore(last)}>
                  Mostrar mais
                </Button>
              )}
            </div>
          );
        }}
      </Loaded>
    </>
  );
}

function Entry({
  entry,
  showProject,
  onOpenCommit,
  onUndo,
}: {
  entry: TimelineEntry;
  showProject: boolean;
  onOpenCommit: (projectId: string, hash: string) => void;
  onUndo: (operationId: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const { type, at, title, author, commit, operationId, localId, projectId, changes } = entry;
  const place = projectId === null ? 'Pessoal' : entry.projectName;
  const source = {
    COMMIT: `commit de ${author}`,
    OPERATION: 'pelo aplicativo',
    LOCAL: 'fora do Git, data em que foi percebida',
  }[type];

  return (
    <li className="border-b">
      <div className="grid grid-cols-[48px_1fr_auto] items-start gap-x-3 px-5 py-2">
        <span className="text-sm leading-[1.6] text-muted-foreground tabular-nums">
          {formatTime(at)}
        </span>
        <div className="min-w-0">
          <p className="break-words">{title ?? changes.map(describeChange).join('; ')}</p>
          {type === 'COMMIT' && changes.length > 0 && (
            <ul>
              {changes.slice(0, open ? undefined : 4).map((change, index) => (
                <li key={index} className="text-sm">
                  {describeChange(change)}
                  {change.details.length > 0 && (
                    <span className="break-words text-muted-foreground">
                      : {change.details.join(', ')}
                    </span>
                  )}
                </li>
              ))}
              {!open && changes.length > 4 && (
                <li>
                  <button
                    type="button"
                    className="rounded-sm text-sm text-primary hover:underline"
                    onClick={() => setOpen(true)}
                  >
                    e mais {changes.length - 4}
                  </button>
                </li>
              )}
            </ul>
          )}
          {type === 'LOCAL' &&
            changes.map(
              ({ details }, index) =>
                details.length > 0 && (
                  <p key={index} className="text-sm break-words text-muted-foreground">
                    {details.join(', ')}
                  </p>
                ),
            )}
          <p className="text-sm text-muted-foreground">
            {[showProject && place, source, entry.undone && 'desfeita'].filter(Boolean).join(', ')}
          </p>
        </div>
        <div className="flex gap-2">
          {commit !== null && projectId !== null && (
            <Button onClick={() => onOpenCommit(projectId, commit)}>Ver commit</Button>
          )}
          {type !== 'COMMIT' && (
            <Button aria-expanded={open} onClick={() => setOpen(!open)}>
              Diferenças
            </Button>
          )}
          {operationId !== null && !entry.undone && title?.startsWith('Desfazer') === false && (
            <Button onClick={() => onUndo(operationId)}>Desfazer…</Button>
          )}
        </div>
      </div>
      {open && localId !== null && (
        <FileDiff id={`local:${localId}`} load={() => api.localVersions(localId)} />
      )}
      {open && operationId !== null && <OperationFiles id={operationId} />}
    </li>
  );
}

function OperationFiles({ id }: { id: string }) {
  const [files] = useLoad(`operation:${id}`, () => api.operationFiles(id));
  return (
    <Loaded load={files} waiting="Lendo as diferenças…">
      {(items) => (
        <ChangedFiles
          id={id}
          files={items.map((file) => ({
            path: file.path,
            label: { CREATE: 'novo', UPDATE: 'alterado', DELETE: 'apagado' }[file.action],
            removed: file.action === 'DELETE',
            load: () => Promise.resolve(file),
          }))}
        />
      )}
    </Loaded>
  );
}

function unique(entries: TimelineEntry[]): TimelineEntry[] {
  return [...new Map(entries.map((entry) => [keyOf(entry), entry])).values()];
}

function byDay(entries: TimelineEntry[]): [string, TimelineEntry[]][] {
  const days = new Map<string, TimelineEntry[]>();
  for (const entry of entries) {
    const day = formatDay(entry.at);
    const known = days.get(day);
    if (known) known.push(entry);
    else days.set(day, [entry]);
  }
  return [...days];
}
