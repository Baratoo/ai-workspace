import { useNavigation, type ProjectTab } from '@/app/navigation';
import { ConfirmAction } from '@/components/ui/confirm-action';
import { EmptyState } from '@/components/ui/feedback';
import { Tabs } from '@/components/ui/tabs';
import { GitTab } from '@/features/git/GitTab';
import { GitHubTab } from '@/features/github/GitHubTab';
import { HistoryTab } from '@/features/timeline/HistoryTab';
import { api } from '@/lib/api';
import type { Project } from '@/lib/desktop';
import { ClaudeTab } from './ClaudeTab';
import { ProjectFiles } from './ProjectFiles';
import { ProjectOverview } from './ProjectOverview';

const tabs: { id: ProjectTab; label: string }[] = [
  { id: 'overview', label: 'Visão geral' },
  { id: 'claude', label: 'Claude Code' },
  { id: 'git', label: 'Git' },
  { id: 'history', label: 'Histórico' },
  { id: 'github', label: 'GitHub' },
  { id: 'files', label: 'Arquivos' },
];

export function ProjectDetails({
  project,
  onRemoved,
}: {
  project: Project;
  onRemoved: () => void;
}) {
  const { route, go } = useNavigation();
  const tab = (route.view === 'projects' && route.tab) || 'overview';
  const remove = (
    <ConfirmAction
      label="Remover da lista"
      confirmLabel="Remover"
      consequence={`${project.name} sai do AI Workspace. Nenhum arquivo é apagado do disco.`}
      onConfirm={async () => {
        await api.removeProject(project.id);
        onRemoved();
      }}
    />
  );

  return (
    <main className="flex min-h-0 min-w-0 flex-col">
      <header className="flex h-[52px] shrink-0 items-center border-b px-5">
        <h2 className="truncate text-lg font-semibold">{project.name}</h2>
      </header>
      {project.available ? (
        <Tabs
          label="Seções do projeto"
          tabs={tabs}
          active={tab}
          onChange={(id) => go({ view: 'projects', projectId: project.id, tab: id })}
        >
          {tab === 'overview' && <ProjectOverview project={project} remove={remove} />}
          {tab === 'claude' && <ClaudeTab projectId={project.id} />}
          {tab === 'git' && <GitTab projectId={project.id} />}
          {tab === 'history' && <HistoryTab projectId={project.id} />}
          {tab === 'github' && <GitHubTab projectId={project.id} />}
          {tab === 'files' && <ProjectFiles project={project} />}
        </Tabs>
      ) : (
        <EmptyState title="A pasta do projeto não foi encontrada">
          <p>
            Ela pode ter sido movida, apagada ou estar em um disco desconectado. Quando voltar a{' '}
            <span className="font-mono text-xs select-text">{project.path}</span>, o projeto volta a
            funcionar.
          </p>
          <div className="mt-4 text-foreground">{remove}</div>
        </EmptyState>
      )}
    </main>
  );
}
