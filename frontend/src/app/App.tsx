import { Activity, Boxes, Folder } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Button } from '@/components/ui/button';
import { DiagnosticsView } from '@/features/diagnostics/DiagnosticsView';
import { DirectoriesView } from '@/features/directories/DirectoriesView';
import { ProjectsView } from '@/features/projects/ProjectsView';
import type { BackendState } from '@/lib/desktop';
import { cn } from '@/lib/utils';

const sections = [
  { id: 'projects', label: 'Projetos', icon: Boxes, view: ProjectsView },
  { id: 'directories', label: 'Pastas', icon: Folder, view: DirectoriesView },
  { id: 'diagnostics', label: 'Diagnóstico', icon: Activity, view: DiagnosticsView },
] as const;

type SectionId = (typeof sections)[number]['id'];

const statusLabels: Record<BackendState['status'], string> = {
  starting: 'Iniciando serviço local',
  ready: 'Serviço local ativo',
  failed: 'Serviço local parado',
};

export function App() {
  const backend = useBackendState();
  const [section, setSection] = useState<SectionId>('projects');
  const View = sections.find(({ id }) => id === section)!.view;

  return (
    <div className="grid h-full grid-cols-[164px_1fr] min-[1000px]:grid-cols-[196px_1fr]">
      <nav aria-label="Principal" className="flex flex-col gap-0.5 border-r bg-rail p-2.5">
        <p className="px-2.5 pt-1.5 pb-3 font-semibold">AI Workspace</p>
        {sections.map(({ id, label, icon: Icon }) => (
          <button
            key={id}
            type="button"
            aria-current={section === id ? 'page' : undefined}
            onClick={() => setSection(id)}
            className={cn(
              'flex h-8 items-center gap-2.5 rounded-md px-2.5 text-left transition-colors',
              section === id ? 'bg-selected font-medium' : 'hover:bg-hover',
            )}
          >
            <Icon aria-hidden size={16} strokeWidth={1.75} />
            {label}
          </button>
        ))}
        <p
          role="status"
          className={cn(
            'mt-auto px-2.5 pb-1 text-xs text-muted-foreground',
            backend.status === 'failed' && 'text-destructive',
          )}
        >
          {statusLabels[backend.status]}
        </p>
      </nav>
      {backend.status === 'ready' ? (
        <View />
      ) : (
        <main className="p-6">
          {backend.status === 'failed' && <BackendFailure message={backend.message} />}
        </main>
      )}
    </div>
  );
}

function BackendFailure({ message }: { message: string }) {
  return (
    <div role="alert" className="max-w-[60ch]">
      <h1 className="text-lg font-semibold">O serviço local não está disponível</h1>
      <p className="mt-1 text-muted-foreground">{message}</p>
      <div className="mt-4 flex gap-2">
        <Button variant="primary" onClick={() => void window.desktop.restartBackend()}>
          Reiniciar serviço
        </Button>
        <Button onClick={() => void window.desktop.openLogs()}>Abrir logs</Button>
      </div>
    </div>
  );
}

function useBackendState(): BackendState {
  const [state, setState] = useState<BackendState>({ status: 'starting' });
  useEffect(() => {
    let current = true;
    const unsubscribe = window.desktop.onBackendState((next) => {
      current = false;
      setState(next);
    });
    // Um aviso recebido durante a consulta é mais recente que a resposta dela.
    void window.desktop.getBackendState().then((initial) => {
      if (current) setState(initial);
    });
    return () => {
      // No desenvolvimento o React inscreve duas vezes; a primeira resposta chegaria atrasada e
      // apagaria um aviso de falha mais recente.
      current = false;
      unsubscribe();
    };
  }, []);
  return state;
}
