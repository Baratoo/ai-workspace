import { Plus } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ConfirmAction } from '@/components/ui/confirm-action';
import { EmptyState } from '@/components/ui/feedback';
import { ListColumn, PathItem } from '@/components/ui/list-column';
import { DiscoveryPanel } from '@/features/projects/DiscoveryPanel';
import { PersonalConfig } from '@/features/settings/PersonalConfig';
import { api } from '@/lib/api';
import type { AuthorizedDirectory, Project } from '@/lib/desktop';
import { splitPath } from '@/lib/paths';
import { useLoad } from '@/lib/use-load';

const loadAll = async () => {
  const [directories, projects] = await Promise.all([api.directories(), api.projects()]);
  return { directories, projects };
};

export function DirectoriesView() {
  const [loaded, reload] = useLoad('directories', loadAll);
  const [selectedId, setSelectedId] = useState<string>();
  const [searching, setSearching] = useState(false);
  const [message, setMessage] = useState<string>();

  const { directories, projects } =
    loaded.status === 'ready' ? loaded.data : { directories: [], projects: [] };
  const selected = directories.find(({ id }) => id === selectedId) ?? directories[0];

  function select(id: string | undefined, search = false) {
    setSelectedId(id);
    setSearching(search);
  }

  async function authorize() {
    setMessage(undefined);
    const result = await window.desktop.addDirectory();
    if (result.status === 'rejected') setMessage(result.message);
    if (result.status !== 'done') return;
    select(result.value.id, true);
    reload();
  }

  return (
    <div className="grid min-h-0 min-w-0 grid-cols-[216px_1fr] min-[1000px]:grid-cols-[264px_1fr]">
      <ListColumn
        title="Pastas"
        label="Pastas autorizadas"
        error={message ?? (loaded.status === 'error' ? loaded.message : undefined)}
        action={
          <Button variant="primary" onClick={() => void authorize()}>
            <Plus aria-hidden size={14} strokeWidth={2} />
            Autorizar
          </Button>
        }
      >
        <ul className="min-h-0 flex-1 overflow-y-auto">
          {directories.map((directory) => (
            <li key={directory.id}>
              <PathItem
                path={directory.path}
                active={directory.id === selected?.id}
                onSelect={() => select(directory.id)}
              />
            </li>
          ))}
        </ul>
        <PersonalConfig />
      </ListColumn>
      {selected && searching ? (
        <DiscoveryPanel
          key={selected.id}
          directory={selected}
          onAdded={() => {
            setSearching(false);
            reload();
          }}
          onClose={() => setSearching(false)}
        />
      ) : selected ? (
        <DirectoryDetails
          key={selected.id}
          directory={selected}
          projects={projects.filter(({ directoryId }) => directoryId === selected.id)}
          onSearch={() => setSearching(true)}
          onRevoked={() => {
            select(undefined);
            reload();
          }}
        />
      ) : (
        <main>
          {loaded.status === 'ready' && (
            <EmptyState title="Nenhuma pasta autorizada">
              <p>
                O AI Workspace só lê as pastas que você autorizar. Autorize uma pasta para procurar
                projetos dentro dela.
              </p>
            </EmptyState>
          )}
        </main>
      )}
    </div>
  );
}

function DirectoryDetails({
  directory,
  projects,
  onSearch,
  onRevoked,
}: {
  directory: AuthorizedDirectory;
  projects: Project[];
  onSearch: () => void;
  onRevoked: () => void;
}) {
  return (
    <main className="flex min-h-0 min-w-0 flex-col">
      <header className="flex h-[52px] shrink-0 items-center justify-between gap-4 border-b px-5">
        <h2 className="truncate text-lg font-semibold">{splitPath(directory.path).name}</h2>
        <Button onClick={onSearch}>Procurar projetos</Button>
      </header>
      <div className="overflow-y-auto px-5 py-4">
        <p className="font-mono text-xs break-all text-muted-foreground select-text">
          {directory.path}
        </p>
        <h3 className="mt-5 font-medium">Projetos desta pasta</h3>
        {projects.length === 0 ? (
          <p className="mt-1 text-muted-foreground">Nenhum projeto adicionado a partir dela.</p>
        ) : (
          <ul className="mt-1">
            {projects.map(({ id, name }) => (
              <li key={id} className="py-0.5">
                {name}
              </li>
            ))}
          </ul>
        )}
        <section className="mt-6 border-t pt-4">
          <ConfirmAction
            label="Remover acesso"
            confirmLabel="Remover"
            consequence={consequence(projects.length)}
            onConfirm={async () => {
              await api.revoke(directory.id);
              onRevoked();
            }}
          />
        </section>
      </div>
    </main>
  );
}

function consequence(projects: number): string {
  const kept = 'Nenhum arquivo é apagado do disco.';
  if (projects === 0) return `O aplicativo deixa de ler esta pasta. ${kept}`;
  return projects === 1
    ? `1 projeto sai da lista junto com a pasta. ${kept}`
    : `${projects} projetos saem da lista junto com a pasta. ${kept}`;
}
