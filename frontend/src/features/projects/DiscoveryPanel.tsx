import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { EmptyState, ErrorMessage, Loaded } from '@/components/ui/feedback';
import { api, type Candidate } from '@/lib/api';
import type { AuthorizedDirectory, Project } from '@/lib/desktop';
import { splitPath } from '@/lib/paths';
import { useLoad } from '@/lib/use-load';
import { describeMarkers } from './markers';

interface Props {
  directory: AuthorizedDirectory;
  onAdded: (projects: Project[]) => void;
  onClose: () => void;
}

/** Mostra os projetos encontrados em um diretório; só entram os que o usuário confirmar. */
export function DiscoveryPanel({ directory, onAdded, onClose }: Props) {
  const [result] = useLoad(`candidates:${directory.id}`, () => api.candidates(directory.id));
  return (
    <main className="flex min-h-0 min-w-0 flex-col">
      <header className="flex h-[52px] shrink-0 items-center justify-between gap-4 border-b px-5">
        <h2 className="truncate text-lg font-semibold">
          Projetos em {splitPath(directory.path).name}
        </h2>
        <Button onClick={onClose}>Fechar</Button>
      </header>
      <Loaded load={result} waiting="Procurando projetos…">
        {({ candidates, partial }) =>
          candidates.length === 0 ? (
            <EmptyState title="Nenhum projeto encontrado">
              <p>
                A busca procura repositórios Git, configuração do Claude Code e arquivos como
                pom.xml, package.json e .dproj, até três níveis abaixo da pasta. Você ainda pode
                adicionar uma pasta individualmente.
              </p>
            </EmptyState>
          ) : (
            <CandidateForm
              directoryId={directory.id}
              candidates={candidates}
              partial={partial}
              onAdded={onAdded}
            />
          )
        }
      </Loaded>
    </main>
  );
}

function CandidateForm({
  directoryId,
  candidates,
  partial,
  onAdded,
}: {
  directoryId: string;
  candidates: Candidate[];
  partial: boolean;
  onAdded: (projects: Project[]) => void;
}) {
  const [chosen, setChosen] = useState(() => new Set(initialChoice(candidates)));
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const available = candidates.filter(({ added }) => !added);

  function toggle(path: string) {
    setChosen((current) => {
      const next = new Set(current);
      if (!next.delete(path)) next.add(path);
      return next;
    });
  }

  async function add() {
    setBusy(true);
    setError(undefined);
    try {
      onAdded(await api.addProjects(directoryId, [...chosen]));
    } catch (failure) {
      setError((failure as Error).message);
      setBusy(false);
    }
  }

  return (
    <form
      className="flex min-h-0 flex-col"
      onSubmit={(event) => {
        event.preventDefault();
        void add();
      }}
    >
      {partial && (
        <p role="status" className="border-b px-5 py-2.5 text-sm text-muted-foreground">
          A pasta é muito grande e a busca parou antes do fim. Projetos podem ter ficado de fora.
        </p>
      )}
      <ul className="overflow-y-auto py-1.5">
        {candidates.map(({ path, name, markers, added }) => (
          <li key={path}>
            <label className="flex min-h-[33px] items-center gap-2.5 px-5 py-1 hover:bg-hover">
              <input
                type="checkbox"
                className="size-4 accent-primary"
                checked={added || chosen.has(path)}
                disabled={added}
                onChange={() => toggle(path)}
              />
              <span className="min-w-0 truncate">
                {path === '' ? `${name} (a própria pasta)` : name}
                {path.includes('\\') && (
                  <span className="ml-2 font-mono text-xs text-muted-foreground">{path}</span>
                )}
              </span>
              <span className="ml-auto shrink-0 text-sm text-muted-foreground">
                {added ? 'já adicionado' : describeMarkers(markers)}
              </span>
            </label>
          </li>
        ))}
      </ul>
      <footer className="flex shrink-0 items-center gap-3 border-t px-5 py-3">
        {available.length === 0 ? (
          <p className="text-muted-foreground">Todos os projetos encontrados já estão na lista.</p>
        ) : (
          <Button type="submit" variant="primary" disabled={busy || chosen.size === 0}>
            {chosen.size === 1 ? 'Adicionar 1 projeto' : `Adicionar ${chosen.size} projetos`}
          </Button>
        )}
        {error !== undefined && <ErrorMessage>{error}</ErrorMessage>}
      </footer>
    </form>
  );
}

/** Tudo marcado, menos a própria pasta quando há projetos dentro dela. */
function initialChoice(candidates: Candidate[]): string[] {
  const paths = candidates.filter(({ added }) => !added).map(({ path }) => path);
  return candidates.length > 1 ? paths.filter((path) => path !== '') : paths;
}
