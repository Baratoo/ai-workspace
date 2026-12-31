import { ArrowUpRight, File, Folder } from 'lucide-react';
import { useRef, useState, type Ref } from 'react';
import { Loaded } from '@/components/ui/feedback';
import { api, type DirectoryEntry } from '@/lib/api';
import type { Project } from '@/lib/desktop';
import { formatSize } from '@/lib/format';
import { splitPath } from '@/lib/paths';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';

export function ProjectFiles({ project }: { project: Project }) {
  const [segments, setSegments] = useState<string[]>([]);
  const path = useRef<HTMLElement>(null);
  const [listing] = useLoad(segments.join('/'), () => api.entries(project.id, segments), {
    refreshOnFocus: true,
  });

  // O item clicado sai da tela; sem isto, quem usa teclado voltaria ao início da janela.
  function navigate(next: string[]) {
    setSegments(next);
    path.current?.focus();
  }

  return (
    <>
      <PathBar ref={path} path={project.path} segments={segments} onNavigate={navigate} />
      <Loaded load={listing} waiting="Lendo a pasta…">
        {({ entries, truncated }) => (
          <div className="overflow-y-auto py-1.5">
            {entries.length === 0 && (
              <p className="px-5 py-2 text-muted-foreground">Esta pasta está vazia.</p>
            )}
            <ul>
              {entries.map((entry) => (
                <li key={entry.name}>
                  <Entry entry={entry} onOpen={() => navigate([...segments, entry.name])} />
                </li>
              ))}
            </ul>
            {truncated && (
              <p className="px-5 py-2 text-muted-foreground">
                Mostrando os primeiros {entries.length} itens.
              </p>
            )}
          </div>
        )}
      </Loaded>
    </>
  );
}

/** O caminho real, com destaque a partir de onde o aplicativo tem permissão de leitura. */
function PathBar({
  ref,
  path,
  segments,
  onNavigate,
}: {
  ref: Ref<HTMLElement>;
  path: string;
  segments: string[];
  onNavigate: (segments: string[]) => void;
}) {
  const { parent, name } = splitPath(path);
  return (
    <nav
      ref={ref}
      tabIndex={-1}
      aria-label="Caminho"
      className="flex h-[38px] shrink-0 items-center overflow-x-auto border-b px-5 font-mono text-xs whitespace-nowrap"
    >
      <span className="text-muted-foreground" title="Fora do acesso do aplicativo">
        {parent}
      </span>
      <span className="ml-1 flex items-center rounded-sm bg-selected text-primary">
        {[name, ...segments].map((segment, depth) => (
          <span key={depth} className="flex items-center">
            {depth > 0 && <span aria-hidden>\</span>}
            <button
              type="button"
              aria-current={depth === segments.length ? 'location' : undefined}
              onClick={() => onNavigate(segments.slice(0, depth))}
              className="rounded-sm px-1.5 py-1 hover:underline"
            >
              {segment}
            </button>
          </span>
        ))}
      </span>
    </nav>
  );
}

const icons = { DIRECTORY: Folder, FILE: File, LINK: ArrowUpRight };

function Entry({ entry, onOpen }: { entry: DirectoryEntry; onOpen: () => void }) {
  const Icon = icons[entry.type];
  const isDirectory = entry.type === 'DIRECTORY';
  const content = (
    <>
      <Icon
        aria-hidden
        size={16}
        strokeWidth={1.75}
        className={cn('shrink-0', isDirectory ? 'text-primary' : 'text-muted-foreground')}
      />
      <span className="truncate">{entry.name}</span>
      <span className="ml-auto shrink-0 text-sm text-muted-foreground tabular-nums">
        {entry.type === 'LINK' && 'link, não seguido'}
        {entry.size !== null && formatSize(entry.size)}
      </span>
    </>
  );
  const row = 'flex h-[33px] w-full items-center gap-2.5 px-5 text-left';
  return isDirectory ? (
    <button type="button" onClick={onOpen} className={cn(row, 'transition-colors hover:bg-hover')}>
      {content}
    </button>
  ) : (
    <div className={row}>{content}</div>
  );
}
