import { Info, OctagonAlert, TriangleAlert } from 'lucide-react';
import { useState } from 'react';
import { Loaded } from '@/components/ui/feedback';
import type { FileContent, FileEntry, Finding } from '@/lib/api';
import { formatSize } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';

interface Props {
  files: FileEntry[];
  findings: Finding[];
  complete?: boolean;
  /** Identifica o recurso, para que o arquivo de um nunca apareça em outro. */
  sourceKey: string;
  loadFile: (path: string) => Promise<FileContent>;
}

/** O que o recurso pode fazer e todos os seus arquivos, sempre como texto. */
export function Contents({ files, findings, complete = true, sourceKey, loadFile }: Props) {
  const [chosen, setChosen] = useState<string>();
  const selected =
    files.find(({ path }) => path === chosen) ??
    files.find(({ path }) => path === 'SKILL.md') ??
    files[0];

  return (
    <>
      <Findings findings={findings} />
      {files.length > 1 && (
        <section aria-label="Arquivos" className="mt-6">
          <h4 className="px-5 font-medium">
            Arquivos{' '}
            <span className="font-normal text-muted-foreground tabular-nums">{files.length}</span>
          </h4>
          <FileList files={files} selected={selected?.path} onSelect={setChosen} />
          {!complete && (
            <p className="px-5 py-2 text-sm text-muted-foreground">
              Há links, arquivos grandes ou em excesso, que não foram inspecionados. O aplicativo
              não altera nem copia esta pasta.
            </p>
          )}
        </section>
      )}
      {selected?.readable && (
        <FilePreview
          key={selected.path}
          sourceKey={sourceKey}
          path={selected.path}
          loadFile={loadFile}
        />
      )}
    </>
  );
}

export function FileList({
  files,
  selected,
  onSelect,
}: {
  files: FileEntry[];
  selected: string | undefined;
  onSelect: (path: string) => void;
}) {
  return (
    <ul className="mt-1.5">
      {files.map(({ path, size, readable }) => (
        <li key={path}>
          <button
            type="button"
            disabled={!readable}
            aria-current={path === selected || undefined}
            onClick={() => onSelect(path)}
            className={cn(
              'flex min-h-[29px] w-full items-center gap-3 px-5 text-left transition-colors',
              path === selected ? 'bg-selected' : 'enabled:hover:bg-hover',
            )}
          >
            <span className="min-w-0 truncate font-mono text-xs">{path}</span>
            <span className="ml-auto shrink-0 text-sm text-muted-foreground tabular-nums">
              {readable ? formatSize(size ?? 0) : 'não lido: link ou muito grande'}
            </span>
          </button>
        </li>
      ))}
    </ul>
  );
}

function FilePreview({
  sourceKey,
  path,
  loadFile,
}: {
  sourceKey: string;
  path: string;
  loadFile: (path: string) => Promise<FileContent>;
}) {
  const [content] = useLoad(`${sourceKey}:${path}`, () => loadFile(path));
  return (
    <section aria-label={`Conteúdo de ${path}`} className="mt-4 border-t">
      <Loaded load={content} waiting="Lendo o arquivo…">
        {({ text, problem }) =>
          text === null ? (
            <p className="px-5 py-4 text-muted-foreground">{problem}</p>
          ) : (
            <pre className="px-5 py-4 font-mono text-xs leading-[1.6] break-words whitespace-pre-wrap select-text">
              {text || '(arquivo vazio)'}
            </pre>
          )
        }
      </Loaded>
    </section>
  );
}

const levels = {
  BLOCKING: { icon: OctagonAlert, className: 'text-destructive' },
  ATTENTION: { icon: TriangleAlert, className: 'text-primary' },
  INFO: { icon: Info, className: 'text-muted-foreground' },
};

export function Findings({ findings }: { findings: Finding[] }) {
  return (
    <section aria-label="Inspeção" className="mt-5 px-5">
      <h4 className="font-medium">Inspeção</h4>
      <p className="max-w-[75ch] text-sm text-muted-foreground">
        Aponta o que merece atenção, mas não garante segurança. Leia os arquivos.
      </p>
      {findings.length === 0 ? (
        <p className="mt-2">Nenhum script, hook ou permissão encontrado.</p>
      ) : (
        <ul className="mt-2 space-y-2">
          {findings.map(({ level, code, title, items }) => {
            const { icon: Icon, className } = levels[level];
            return (
              <li key={code} className="flex gap-2.5">
                <Icon
                  aria-hidden
                  size={16}
                  strokeWidth={1.75}
                  className={cn('mt-0.5 shrink-0', className)}
                />
                <div className="min-w-0">
                  <p>{title}</p>
                  {items.length > 0 && (
                    <ul className="font-mono text-xs text-muted-foreground select-text">
                      {items.map((item, index) => (
                        <li key={index} className="py-px break-words">
                          {item}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
