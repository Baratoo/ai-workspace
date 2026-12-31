import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { Select } from '@/components/ui/field';
import { Toolbar } from '@/components/ui/toolbar';
import { api, type GitHubEntry, type GitHubLimit, type GitHubList } from '@/lib/api';
import { formatDateTime, formatTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { stateLabels } from './labels';

const sections: { id: GitHubList; label: string; empty: string }[] = [
  { id: 'pulls', label: 'Pull requests', empty: 'Nenhum Pull Request nesta situação.' },
  { id: 'issues', label: 'Issues', empty: 'Nenhuma issue nesta página.' },
  { id: 'commits', label: 'Commits', empty: 'Nenhum commit.' },
  { id: 'branches', label: 'Branches', empty: 'Nenhuma branch.' },
  { id: 'releases', label: 'Releases', empty: 'Nenhuma release publicada.' },
  { id: 'runs', label: 'Actions', empty: 'Nenhuma execução do GitHub Actions.' },
];

/**
 * Consulta a um repositório no GitHub, só leitura.
 *
 * @param account muda quando a conta muda, e as listas são refeitas
 */
export function RepositoryPanel({
  repository,
  account,
}: {
  /** No formato `dono/nome`. */
  repository: string;
  account: string;
}) {
  const [section, setSection] = useState<GitHubList>('pulls');
  const [state, setState] = useState('open');
  const [branch, setBranch] = useState<string>();
  const [page, setPage] = useState(1);
  const { empty } = sections.find(({ id }) => id === section)!;
  const filter = {
    page: String(page),
    ...((section === 'pulls' || section === 'issues') && { state }),
    ...(section === 'commits' && branch !== undefined && { branch }),
  };
  const filtered = 'state' in filter || section === 'commits';
  const [entries] = useLoad(
    `github:${account}:${repository}:${section}:${JSON.stringify(filter)}`,
    () => api.gitHubList(repository, section, filter),
  );

  function show(next: GitHubList, from?: string) {
    setSection(next);
    setBranch(from);
    setPage(1);
  }

  return (
    <>
      <Toolbar>
        <nav aria-label="GitHub" className="mr-auto flex flex-wrap gap-0.5">
          {sections.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              aria-current={section === id ? 'page' : undefined}
              onClick={() => show(id)}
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
        {'state' in filter && (
          <div className="px-5 py-3">
            <Select
              aria-label="Situação"
              value={state}
              onChange={(event) => {
                setState(event.target.value);
                setPage(1);
              }}
              className="w-[160px]"
            >
              <option value="open">Abertos</option>
              <option value="closed">Fechados</option>
              <option value="all">Todos</option>
            </Select>
          </div>
        )}
        {section === 'commits' && (
          <div className="flex min-h-[30px] flex-wrap items-center gap-2 px-5 py-3">
            <span>
              {branch === undefined ? 'Na branch padrão do repositório' : `Na branch ${branch}`}
            </span>
            {branch !== undefined && (
              <Button onClick={() => show('commits')}>Ver a branch padrão</Button>
            )}
          </div>
        )}
        <Loaded load={entries} waiting="Consultando o GitHub…">
          {({ items, more, limit }) => (
            <>
              {items.length === 0 && <p className="px-5 py-4 text-muted-foreground">{empty}</p>}
              <ul className={cn('empty:hidden', filtered && 'border-t')}>
                {items.map((entry) => (
                  <Row
                    key={entry.id}
                    entry={entry}
                    repository={repository}
                    checks={section === 'pulls' || section === 'commits'}
                    action={
                      section === 'branches' && (
                        <Button
                          aria-label={`Commits de ${entry.title}`}
                          onClick={() => show('commits', entry.title)}
                        >
                          Commits
                        </Button>
                      )
                    }
                  />
                ))}
              </ul>
              {(page > 1 || more) && (
                <div className="flex items-center gap-2 px-5 pt-3">
                  <Button disabled={page === 1} onClick={() => setPage(page - 1)}>
                    Anteriores
                  </Button>
                  <Button disabled={!more} onClick={() => setPage(page + 1)}>
                    Próximos
                  </Button>
                  <span className="text-sm text-muted-foreground tabular-nums">Página {page}</span>
                </div>
              )}
              <LimitNote limit={limit} />
            </>
          )}
        </Loaded>
      </div>
    </>
  );
}

export function LimitNote({ limit }: { limit: GitHubLimit | null }) {
  return (
    limit && (
      <p className="px-5 pt-3 text-sm text-muted-foreground tabular-nums">
        Restam {limit.remaining} de {limit.total} consultas ao GitHub até as{' '}
        {formatTime(limit.resetAt)}.
      </p>
    )
  );
}

function Row({
  entry,
  repository,
  checks,
  action,
}: {
  entry: GitHubEntry;
  repository: string;
  checks: boolean;
  action: ReactNode;
}) {
  const [open, setOpen] = useState(false);
  const { title, label, author, date, detail, sha } = entry;
  const facts = [author, date && formatDateTime(date), detail].filter(Boolean).join(', ');
  return (
    <li className="border-b">
      <div className="flex items-center gap-2 pr-5">
        <OpenOnGitHub url={entry.url}>
          <span className="block truncate">{title}</span>
          <span className="block truncate text-sm text-muted-foreground tabular-nums">
            {label && label !== title && <span className="font-mono text-xs">{label} </span>}
            {entry.state && <StateLabel state={entry.state} />}
            {entry.state && facts && ', '}
            {facts}
          </span>
        </OpenOnGitHub>
        {action}
        {checks && sha && (
          <Button
            aria-expanded={open}
            aria-label={`Verificações de ${title}`}
            onClick={() => setOpen(!open)}
          >
            Verificações
          </Button>
        )}
      </div>
      {open && sha && <Checks repository={repository} sha={sha} />}
    </li>
  );
}

function StateLabel({ state }: { state: NonNullable<GitHubEntry['state']> }) {
  const alert = state === 'FAILURE' || state === 'ACTION_REQUIRED';
  return <span className={cn(alert && 'text-destructive')}>{stateLabels[state]}</span>;
}

/** Linha que abre a página no navegador. Verificações de outros serviços não têm página aqui. */
function OpenOnGitHub({ url, children }: { url: string; children: ReactNode }) {
  const className = 'min-w-0 flex-1 py-1.5 pl-5 text-left';
  return url.startsWith('https://github.com/') ? (
    <button
      type="button"
      title="Abrir no GitHub"
      onClick={() => void window.desktop.openGitHub(url)}
      className={cn(className, 'transition-colors hover:bg-hover')}
    >
      {children}
    </button>
  ) : (
    <div className={className}>{children}</div>
  );
}

function Checks({ repository, sha }: { repository: string; sha: string }) {
  const [checks] = useLoad(`checks:${repository}:${sha}`, () => api.gitHubChecks(repository, sha));
  return (
    <Loaded load={checks} waiting="Lendo as verificações…">
      {({ items, more }) => (
        <div className="pb-2 pl-5">
          {items.length === 0 ? (
            <p className="px-5 text-sm text-muted-foreground">Nenhuma verificação neste commit.</p>
          ) : (
            <ul aria-label="Verificações">
              {items.map((check) => (
                <li key={check.id} className="flex text-sm">
                  <OpenOnGitHub url={check.url}>
                    {check.title}
                    {check.state && (
                      <span className="text-muted-foreground">
                        , <StateLabel state={check.state} />
                      </span>
                    )}
                  </OpenOnGitHub>
                </li>
              ))}
            </ul>
          )}
          {more && (
            <p className="px-5 text-sm text-muted-foreground">Há mais verificações no GitHub.</p>
          )}
        </div>
      )}
    </Loaded>
  );
}
