import { structuredPatch } from 'diff';
import { useMemo } from 'react';
import { cn } from '@/lib/utils';

/** Diferença linha a linha, só com os trechos alterados e três linhas de contexto. */
export function DiffView({ before, after }: { before: string; after: string }) {
  const patch = useMemo(
    // O limite evita travar a janela com textos muito grandes e sem semelhança.
    () => structuredPatch('', '', before, after, '', '', { context: 3, maxEditLength: 4000 }),
    [before, after],
  );
  if (!patch) {
    return (
      <p className="px-5 py-4 text-muted-foreground">
        As versões são diferentes demais para mostrar linha a linha.
      </p>
    );
  }
  if (patch.hunks.length === 0) {
    return <p className="px-5 py-4 text-muted-foreground">Nenhuma diferença.</p>;
  }
  return (
    <div className="py-2 font-mono text-xs leading-[1.6] select-text">
      {patch.hunks.map((hunk, index) => (
        <div key={index}>
          <p className="px-5 py-1 text-muted-foreground">Linha {Math.max(hunk.newStart, 1)}</p>
          {hunk.lines.map((line, position) => (
            <DiffLine key={position} line={line} />
          ))}
        </div>
      ))}
    </div>
  );
}

function DiffLine({ line }: { line: string }) {
  const sign = line[0];
  if (sign === '\\') {
    return <p className="px-5 pl-10 text-muted-foreground">(sem quebra de linha no final)</p>;
  }
  return (
    <p
      className={cn(
        'flex px-5 break-words whitespace-pre-wrap',
        sign === '+' && 'bg-added-surface text-added',
        sign === '-' && 'bg-removed-surface text-destructive',
      )}
    >
      <span className="w-5 shrink-0 select-none">
        {sign === '-' ? '−' : sign === '+' ? '+' : ''}
        <span className="sr-only">
          {sign === '-' ? ' removida: ' : sign === '+' ? ' adicionada: ' : ''}
        </span>
      </span>
      <span className="min-w-0 break-words">{line.slice(1) || ' '}</span>
    </p>
  );
}
