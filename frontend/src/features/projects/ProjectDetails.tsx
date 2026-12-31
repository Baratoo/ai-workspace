import { useState } from 'react';
import { ConfirmAction } from '@/components/ui/confirm-action';
import { EmptyState } from '@/components/ui/feedback';
import { Tabs } from '@/components/ui/tabs';
import { InstructionsView } from '@/features/instructions/InstructionsView';
import { InventoryView } from '@/features/settings/InventoryView';
import { SkillsView } from '@/features/skills/SkillsView';
import { api } from '@/lib/api';
import type { Project } from '@/lib/desktop';
import { ProjectFiles } from './ProjectFiles';
import { ProjectOverview } from './ProjectOverview';

const tabs = [
  { id: 'overview', label: 'Visão geral' },
  { id: 'settings', label: 'Configurações' },
  { id: 'instructions', label: 'Instruções' },
  { id: 'skills', label: 'Skills' },
  { id: 'files', label: 'Arquivos' },
] as const;

type TabId = (typeof tabs)[number]['id'];

export function ProjectDetails({
  project,
  onRemoved,
}: {
  project: Project;
  onRemoved: () => void;
}) {
  const [tab, setTab] = useState<TabId>('overview');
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
        <Tabs label="Seções do projeto" tabs={tabs} active={tab} onChange={setTab}>
          {tab === 'overview' && <ProjectOverview project={project} remove={remove} />}
          {tab === 'settings' && <InventoryView projectId={project.id} />}
          {tab === 'instructions' && <InstructionsView projectId={project.id} />}
          {tab === 'skills' && <SkillsView projectId={project.id} />}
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
