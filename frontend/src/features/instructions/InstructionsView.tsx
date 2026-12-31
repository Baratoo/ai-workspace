import { useState } from 'react';
import { Loaded } from '@/components/ui/feedback';
import { api, type InstructionsSummary } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { InstructionsEditor } from './InstructionsEditor';

const labels: Record<string, string> = {
  project: 'CLAUDE.md',
  folder: '.claude/CLAUDE.md',
  local: 'CLAUDE.local.md',
  personal: 'Pessoal',
  managed: 'Organização',
};

export function InstructionsView({ projectId }: { projectId: string }) {
  const [files, reload] = useLoad(`instructions:${projectId}`, () => api.instructions(projectId), {
    refreshOnFocus: true,
  });
  const [chosen, setChosen] = useState<string>();
  return (
    <Loaded load={files} waiting="Lendo as instruções…">
      {(items) => {
        const selected =
          items.find(({ key }) => key === chosen) ?? items.find(({ exists }) => exists) ?? items[0];
        return (
          selected && (
            <>
              <FilePicker items={items} selected={selected.key} onSelect={setChosen} />
              <InstructionsEditor
                key={selected.key}
                projectId={projectId}
                fileKey={selected.key}
                onSaved={reload}
              />
            </>
          )
        );
      }}
    </Loaded>
  );
}

function FilePicker({
  items,
  selected,
  onSelect,
}: {
  items: InstructionsSummary[];
  selected: string;
  onSelect: (key: string) => void;
}) {
  return (
    <nav
      aria-label="Arquivos de instruções"
      className="flex shrink-0 flex-wrap gap-1 border-b px-4 py-1.5"
    >
      {items.map(({ key, path, exists }) => (
        <button
          key={key}
          type="button"
          title={path}
          aria-current={key === selected || undefined}
          onClick={() => onSelect(key)}
          className={cn(
            'h-[26px] rounded-md px-2 text-sm whitespace-nowrap transition-colors',
            key === selected ? 'bg-selected font-medium' : 'hover:bg-hover',
            !exists && 'text-muted-foreground',
          )}
        >
          {labels[key] ?? key}
          {!exists && ' (não existe)'}
        </button>
      ))}
    </nav>
  );
}
