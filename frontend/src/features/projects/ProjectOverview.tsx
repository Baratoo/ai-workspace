import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage } from '@/components/ui/feedback';
import type { Program, Project } from '@/lib/desktop';
import { GitDetails } from './GitSummary';
import { useLoad } from '@/lib/use-load';

const programLabels: Record<Program, string> = {
  explorer: 'Explorador',
  terminal: 'PowerShell',
  vscode: 'VS Code',
  intellij: 'IntelliJ IDEA',
};

export function ProjectOverview({ project, remove }: { project: Project; remove: ReactNode }) {
  const { claude, technologies } = project.markers;
  return (
    <div className="overflow-y-auto px-5 py-4">
      <dl className="grid grid-cols-[150px_1fr] gap-y-2.5">
        <Fact label="Pasta">
          <span className="font-mono text-xs break-all select-text">{project.path}</span>
        </Fact>
        <Fact label="Tecnologias">{technologies.join(', ') || 'Nenhuma identificada'}</Fact>
        <Fact label="Claude Code">
          {claude ? 'Configuração encontrada no projeto' : 'Sem configuração no projeto'}
        </Fact>
        <Fact label="Git">
          <GitDetails projectId={project.id} />
        </Fact>
      </dl>
      <OpenWith projectId={project.id} />
      <section className="mt-6 border-t pt-4">{remove}</section>
    </div>
  );
}

export function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="min-w-0">{children}</dd>
    </>
  );
}

function OpenWith({ projectId }: { projectId: string }) {
  const [programs] = useLoad('programs', () => window.desktop.getPrograms());
  const [error, setError] = useState<string>();
  if (programs.status !== 'ready' || programs.data.length === 0) return null;
  return (
    <section className="mt-6">
      <h3 className="font-medium">Abrir em</h3>
      <div className="mt-2 flex flex-wrap gap-2">
        {programs.data.map((program) => (
          <Button
            key={program}
            onClick={async () => setError(await window.desktop.openProject(projectId, program))}
          >
            {programLabels[program]}
          </Button>
        ))}
      </div>
      {error !== undefined && <ErrorMessage className="mt-2">{error}</ErrorMessage>}
    </section>
  );
}
