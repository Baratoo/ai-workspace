import { useNavigation } from '@/app/navigation';
import { TimelineList } from './TimelineList';

export function TimelineView() {
  const { go } = useNavigation();
  return (
    <main className="flex min-h-0 min-w-0 flex-col">
      <header className="flex h-[52px] shrink-0 items-center border-b px-5">
        <h1 className="text-lg font-semibold">Linha do tempo</h1>
      </header>
      <TimelineList
        onOpenCommit={(projectId, commit) =>
          go({ view: 'projects', projectId, tab: 'history', commit })
        }
      />
    </main>
  );
}
