import { ChevronRight } from 'lucide-react';
import { useState } from 'react';
import type { FileVersions } from '@/lib/api';
import { cn } from '@/lib/utils';
import { FileDiff } from './FileDiff';

export interface FileRow {
  path: string;
  /** Situação por extenso: "modificado", "renomeado de x". */
  label: string;
  removed?: boolean;
  load: () => Promise<FileVersions>;
}

/** Lista de arquivos em que cada linha abre a própria diferença. */
export function ChangedFiles({ id, files }: { id: string; files: FileRow[] }) {
  const [open, setOpen] = useState<ReadonlySet<string>>(new Set());

  function toggle(path: string) {
    const next = new Set(open);
    if (!next.delete(path)) next.add(path);
    setOpen(next);
  }

  return (
    <ul className="border-t">
      {files.map(({ path, label, removed, load }) => {
        const expanded = open.has(path);
        return (
          <li key={path} className="border-b">
            <button
              type="button"
              aria-expanded={expanded}
              onClick={() => toggle(path)}
              className="flex min-h-[31px] w-full items-center gap-2 px-5 text-left transition-colors hover:bg-hover"
            >
              <ChevronRight
                aria-hidden
                size={14}
                strokeWidth={1.75}
                className={cn('shrink-0 text-muted-foreground', expanded && 'rotate-90')}
              />
              <span className="min-w-0 truncate font-mono text-xs">{path}</span>
              <span
                className={cn(
                  'ml-auto shrink-0 text-sm text-muted-foreground',
                  removed && 'text-destructive',
                )}
              >
                {label}
              </span>
            </button>
            {expanded && <FileDiff id={`${id}:${path}`} load={load} />}
          </li>
        );
      })}
    </ul>
  );
}
