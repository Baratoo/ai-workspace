import { DiffView } from '@/components/ui/diff-view';
import { Loaded } from '@/components/ui/feedback';
import type { FileVersions } from '@/lib/api';
import { useLoad } from '@/lib/use-load';

/** Diferença de um arquivo, carregada quando é aberta. */
export function FileDiff({ id, load }: { id: string; load: () => Promise<FileVersions> }) {
  const [versions] = useLoad(id, load);
  return (
    <Loaded load={versions} waiting="Lendo as diferenças…">
      {({ before, after, readable }) =>
        readable ? (
          <DiffView before={before ?? ''} after={after ?? ''} />
        ) : (
          <p className="px-5 py-3 text-muted-foreground">
            Arquivo binário, grande demais ou não disponível para mostrar.
          </p>
        )
      }
    </Loaded>
  );
}
