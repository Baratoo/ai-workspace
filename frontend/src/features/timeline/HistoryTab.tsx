import { useNavigation } from '@/app/navigation';
import { CommitDetails } from '@/features/git/CommitDetails';
import { TimelineList } from './TimelineList';

/** Evolução do ambiente de IA de um projeto. */
export function HistoryTab({ projectId }: { projectId: string }) {
  const { route, go, back } = useNavigation();
  const commit = route.view === 'projects' ? route.commit : undefined;
  return commit !== undefined ? (
    <CommitDetails projectId={projectId} hash={commit} onClose={() => back?.()} />
  ) : (
    <TimelineList
      projectId={projectId}
      onOpenCommit={(_, hash) => go({ view: 'projects', projectId, tab: 'history', commit: hash })}
    />
  );
}
