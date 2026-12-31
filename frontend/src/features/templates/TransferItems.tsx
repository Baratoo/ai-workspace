import { useState } from 'react';
import { Button } from '@/components/ui/button';
import type { ComparedItem, Selection } from '@/lib/api';
import { ItemList } from './ItemList';

const isFixed = ({ state, problem }: ComparedItem) =>
  state === 'SAME' || state === 'EXTRA' || problem !== null;

const notes = {
  NEW: undefined,
  SAME: 'Já está igual no destino.',
  CONFLICT: 'O destino tem outra versão. Se marcar, ela será substituída.',
  EXTRA: 'Só existe no destino.',
};

const plural = (total: number, word: string) => `${total} ${word}${total === 1 ? '' : 's'}`;

/** Escolha do que levar. O que o destino já tem de outro jeito só muda se o usuário marcar. */
export function TransferItems({
  items,
  onReview,
}: {
  items: ComparedItem[];
  onReview: (selection: Selection) => Promise<void>;
}) {
  const [selected, setSelected] = useState<ReadonlySet<string>>(
    () =>
      new Set(items.filter((item) => item.state === 'NEW' && !isFixed(item)).map(({ id }) => id)),
  );
  const [busy, setBusy] = useState(false);
  const chosen = items.filter((item) => selected.has(item.id) && !isFixed(item));
  const total = (state: ComparedItem['state']) => items.filter((i) => i.state === state).length;

  if (items.length === 0) {
    return <p className="px-5 py-4 text-muted-foreground">Não há itens para comparar.</p>;
  }
  return (
    <>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 border-b px-5 py-2.5">
        <p role="status" className="mr-auto text-sm text-muted-foreground">
          {[
            `${total('NEW')} a acrescentar`,
            plural(total('CONFLICT'), 'diferente'),
            total('SAME') === 1 ? '1 igual' : `${total('SAME')} iguais`,
            total('EXTRA') > 0 && `${total('EXTRA')} só no destino`,
          ]
            .filter(Boolean)
            .join(', ')}
        </p>
        <Button
          variant="primary"
          disabled={busy || chosen.length === 0}
          onClick={() => {
            setBusy(true);
            void onReview({
              items: chosen.map(({ id }) => id),
              replace: chosen.filter(({ state }) => state === 'CONFLICT').map(({ id }) => id),
            }).finally(() => setBusy(false));
          }}
        >
          Revisar alterações
        </Button>
      </div>
      <div role="region" aria-label="Itens" tabIndex={0} className="overflow-y-auto pb-6">
        <ItemList
          items={items}
          selected={selected}
          onSelect={setSelected}
          disabled={isFixed}
          note={({ state }) => notes[state]}
        />
      </div>
    </>
  );
}
