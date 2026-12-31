import type { ReactNode } from 'react';

/**
 * Faixa de título e ações de um painel. Em pouco espaço, as ações passam para a linha de baixo.
 * Quando ela é o topo da coluna, a coluna define `--toolbar` com a altura dos cabeçalhos vizinhos.
 */
export function Toolbar({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-[var(--toolbar,46px)] shrink-0 flex-wrap items-center gap-2 border-b px-5 py-2">
      {children}
    </div>
  );
}
