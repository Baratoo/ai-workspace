import type { ReactNode } from 'react';
import type { Load } from '@/lib/use-load';
import { cn } from '@/lib/utils';

export function ErrorMessage({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <p role="alert" className={cn('text-destructive', className)}>
      {children}
    </p>
  );
}

/** Espera e erro no lugar do conteúdo; o conteúdo só é montado quando há dados. */
export function Loaded<T>({
  load,
  waiting,
  children,
}: {
  load: Load<T>;
  waiting: string;
  children: (data: T) => ReactNode;
}) {
  if (load.status === 'loading') {
    return (
      <p role="status" className="delayed-notice px-5 py-4 text-muted-foreground">
        {waiting}
      </p>
    );
  }
  if (load.status === 'error') {
    return <ErrorMessage className="px-5 py-4">{load.message}</ErrorMessage>;
  }
  return children(load.data);
}

export function EmptyState({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="max-w-[56ch] p-6">
      <h2 className="text-lg font-semibold">{title}</h2>
      <div className="mt-1 text-muted-foreground">{children}</div>
    </div>
  );
}
