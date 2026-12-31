import type { ReactNode } from 'react';
import { shortenStart, splitPath } from '@/lib/paths';
import { cn } from '@/lib/utils';
import { ErrorMessage } from './feedback';

/** Coluna do meio: título, ação principal e lista. */
export function ListColumn({
  title,
  label,
  action,
  error,
  children,
}: {
  title: string;
  label: string;
  action: ReactNode;
  error?: string | undefined;
  children: ReactNode;
}) {
  return (
    <section aria-label={label} className="flex min-h-0 flex-col border-r">
      <header className="flex h-[52px] shrink-0 items-center justify-between border-b px-4">
        <h1 className="text-lg font-semibold">{title}</h1>
        {action}
      </header>
      {error !== undefined && (
        <ErrorMessage className="border-b px-4 py-2.5 text-sm">{error}</ErrorMessage>
      )}
      {children}
    </section>
  );
}

/** Linha de uma pasta: nome em destaque e o final do caminho, que é o que diferencia. */
export function PathItem({
  path,
  active,
  note,
  onSelect,
}: {
  path: string;
  active: boolean;
  note?: ReactNode;
  onSelect: () => void;
}) {
  const { parent, name } = splitPath(path);
  return (
    <button
      type="button"
      aria-current={active || undefined}
      title={path}
      onClick={onSelect}
      className={cn(
        'block w-full px-4 py-2 text-left transition-colors',
        active ? 'bg-selected' : 'hover:bg-hover',
      )}
    >
      <span className="block truncate font-medium">{name}</span>
      <span className="block truncate font-mono text-xs text-muted-foreground">
        {shortenStart(parent, 31)}
      </span>
      {note}
    </button>
  );
}
