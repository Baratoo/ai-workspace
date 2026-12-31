import { FolderOpen, Folders, Plus } from 'lucide-react';
import { useState, type ComponentType } from 'react';
import { useNavigation } from '@/app/navigation';
import { Button } from '@/components/ui/button';
import { EmptyState } from '@/components/ui/feedback';
import { ListColumn, PathItem } from '@/components/ui/list-column';
import { api } from '@/lib/api';
import type { AuthorizedDirectory } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';
import { DiscoveryPanel } from './DiscoveryPanel';
import { GitSummary } from './GitSummary';
import { ProjectDetails } from './ProjectDetails';

export function ProjectsView() {
  const [projects, reload] = useLoad('projects', api.projects, { refreshOnFocus: true });
  const { route, go } = useNavigation();
  const selectedId = route.view === 'projects' ? route.projectId : undefined;
  const [choosing, setChoosing] = useState(false);
  const [discovering, setDiscovering] = useState<AuthorizedDirectory>();
  const [message, setMessage] = useState<string>();

  const items = projects.status === 'ready' ? projects.data : [];
  const selected = items.find(({ id }) => id === selectedId) ?? items[0];
  const empty = projects.status === 'ready' && items.length === 0;

  function select(id: string | undefined) {
    setDiscovering(undefined);
    // Trocar de projeto mantém a aba: é assim que se compara um com o outro.
    go({
      view: 'projects',
      ...(id !== undefined && { projectId: id }),
      ...(route.view === 'projects' && route.tab && { tab: route.tab }),
      ...(route.view === 'projects' && route.section && { section: route.section }),
    });
  }

  async function addProject() {
    setMessage(undefined);
    const result = await window.desktop.addProject();
    if (result.status === 'rejected') setMessage(result.message);
    if (result.status !== 'done') return;
    setChoosing(false);
    select(result.value.id);
    reload();
  }

  async function addDirectory() {
    setMessage(undefined);
    const result = await window.desktop.addDirectory();
    if (result.status === 'rejected') setMessage(result.message);
    if (result.status !== 'done') return;
    setChoosing(false);
    setDiscovering(result.value);
  }

  return (
    <div className="grid min-h-0 min-w-0 grid-cols-[216px_1fr] min-[1000px]:grid-cols-[264px_1fr]">
      <ListColumn
        title="Projetos"
        label="Projetos"
        error={message ?? (projects.status === 'error' ? projects.message : undefined)}
        action={
          <Button
            variant="primary"
            aria-expanded={choosing}
            onClick={() => setChoosing((current) => !current)}
          >
            <Plus aria-hidden size={14} strokeWidth={2} />
            Adicionar
          </Button>
        }
      >
        {choosing && (
          <div role="group" aria-label="Forma de adicionar" className="border-b py-1.5">
            <AddOption
              icon={FolderOpen}
              title="Um projeto"
              description="A pasta escolhida é o projeto"
              onClick={() => void addProject()}
            />
            <AddOption
              icon={Folders}
              title="Pasta com vários projetos"
              description="Encontra os projetos dentro dela"
              onClick={() => void addDirectory()}
            />
          </div>
        )}
        <ul className="overflow-y-auto">
          {items.map((project) => (
            <li key={project.id}>
              <PathItem
                path={project.path}
                active={!discovering && project.id === selected?.id}
                onSelect={() => select(project.id)}
                note={
                  project.available ? (
                    project.markers.git && <GitSummary projectId={project.id} />
                  ) : (
                    <span className="block text-xs text-destructive">Pasta não encontrada</span>
                  )
                }
              />
            </li>
          ))}
        </ul>
      </ListColumn>
      {discovering ? (
        <DiscoveryPanel
          key={discovering.id}
          directory={discovering}
          onAdded={(added) => {
            select(added[0]?.id);
            reload();
          }}
          onClose={() => setDiscovering(undefined)}
        />
      ) : selected ? (
        <ProjectDetails
          key={selected.id}
          project={selected}
          onRemoved={() => {
            select(undefined);
            reload();
          }}
        />
      ) : (
        <main>
          {empty && (
            <EmptyState title="Nenhum projeto ainda">
              <p>
                Adicione a pasta de um projeto, ou uma pasta que contenha vários, para ver o que o
                Claude Code usa em cada um. O aplicativo só lê as pastas que você escolher.
              </p>
            </EmptyState>
          )}
        </main>
      )}
    </div>
  );
}

function AddOption({
  icon: Icon,
  title,
  description,
  onClick,
}: {
  icon: ComponentType<{ size: number; strokeWidth: number; className: string }>;
  title: string;
  description: string;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex w-full items-start gap-2.5 px-4 py-2 text-left transition-colors hover:bg-hover"
    >
      <Icon size={16} strokeWidth={1.75} className="mt-0.5 shrink-0 text-primary" />
      <span>
        <span className="block font-medium">{title}</span>
        <span className="block text-sm text-muted-foreground">{description}</span>
      </span>
    </button>
  );
}
