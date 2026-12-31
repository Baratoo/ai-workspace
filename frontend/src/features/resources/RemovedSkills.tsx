import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage } from '@/components/ui/feedback';
import { api } from '@/lib/api';
import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';

/** Skills removidas pela versão 0.1, que as guardava à parte. */
export function RemovedSkills({
  projectId,
  onRestored,
}: {
  projectId: string;
  onRestored: () => void;
}) {
  const [removed, reload] = useLoad(`removed:${projectId}`, () => api.removedSkills(projectId));
  const [error, setError] = useState<string>();
  if (removed.status !== 'ready' || removed.data.length === 0) return null;

  async function restore(id: string) {
    setError(undefined);
    try {
      await api.restoreSkill(projectId, id);
      reload();
      onRestored();
    } catch (failure) {
      setError((failure as Error).message);
    }
  }

  return (
    <section aria-label="Removidas" className="mt-6 px-5">
      <h3 className="font-medium">Removidas na versão 0.1</h3>
      {error !== undefined && <ErrorMessage className="mt-1">{error}</ErrorMessage>}
      <ul className="mt-1">
        {removed.data.map(({ id, name, removedAt }) => (
          <li key={id} className="flex items-center gap-3 py-1.5">
            <span className="min-w-0 truncate">{name}</span>
            <span className="text-sm text-muted-foreground">{formatDateTime(removedAt)}</span>
            <Button className="ml-auto" onClick={() => void restore(id)}>
              Restaurar
            </Button>
          </li>
        ))}
      </ul>
    </section>
  );
}
