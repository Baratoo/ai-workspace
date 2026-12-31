import { useId } from 'react';
import type { EnvironmentItem } from '@/lib/api';
import { cn } from '@/lib/utils';
import { groups, nameOf } from './items';

/** Itens agrupados por tipo. Com `selected`, cada linha é uma caixa de seleção. */
export function ItemList<T extends EnvironmentItem>({
  items,
  selected,
  onSelect,
  disabled = ({ problem }) => problem !== null,
  note,
}: {
  items: T[];
  selected?: ReadonlySet<string>;
  onSelect?: (selected: ReadonlySet<string>) => void;
  disabled?: (item: T) => boolean;
  note?: (item: T) => string | undefined;
}) {
  const prefix = useId();
  function mark(changed: T[], checked: boolean) {
    const next = new Set(selected);
    for (const { id } of changed) {
      if (checked) next.add(id);
      else next.delete(id);
    }
    onSelect?.(next);
  }

  return groups.map(({ kind, label }) => {
    const own = items.filter((item) => item.kind === kind);
    if (own.length === 0) return null;
    const available = own.filter((item) => !disabled(item));
    const all = available.length > 0 && available.every(({ id }) => selected?.has(id));
    return (
      <section key={kind} aria-label={label} className="border-b pt-3 pb-2">
        <div className="flex items-center gap-2.5 px-5 pb-1">
          <h3 className="font-medium">{label}</h3>
          {selected && available.length > 1 && (
            <button
              type="button"
              aria-label={`${all ? 'Desmarcar' : 'Marcar'} todos em ${label}`}
              onClick={() => mark(available, !all)}
              className="text-sm text-muted-foreground underline underline-offset-2 hover:text-foreground"
            >
              {all ? 'Desmarcar todos' : 'Marcar todos'}
            </button>
          )}
        </div>
        <ul>
          {own.map((item, index) => {
            const off = disabled(item);
            const id = `${prefix}-${kind}-${index}`;
            const remark = item.problem ?? note?.(item);
            const text = (
              <span className="min-w-0 flex-1">
                <span className={cn('block break-words', off && 'text-muted-foreground')}>
                  {nameOf(item)}
                </span>
                {item.detail !== null && (
                  <span className="block truncate font-mono text-xs text-muted-foreground">
                    {item.detail}
                  </span>
                )}
                {remark !== undefined && (
                  <span id={id} className="block text-sm text-muted-foreground">
                    {remark}
                  </span>
                )}
              </span>
            );
            return (
              <li key={item.id}>
                {selected ? (
                  <label
                    className={cn(
                      'flex items-start gap-2.5 px-5 py-1.5',
                      !off && 'transition-colors hover:bg-hover',
                    )}
                  >
                    <input
                      type="checkbox"
                      className="mt-0.5 size-4 shrink-0 accent-primary"
                      aria-label={nameOf(item)}
                      aria-describedby={remark === undefined ? undefined : id}
                      disabled={off}
                      checked={selected.has(item.id)}
                      onChange={(event) => mark([item], event.target.checked)}
                    />
                    {text}
                  </label>
                ) : (
                  <div className="flex px-5 py-1.5">{text}</div>
                )}
              </li>
            );
          })}
        </ul>
      </section>
    );
  });
}
