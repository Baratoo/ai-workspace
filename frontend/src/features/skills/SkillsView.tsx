import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { scopeLabels, scopedRow, statusLabels } from '@/features/settings/labels';
import { api, type Inventory, type InventoryItem } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { RemovedSkills } from './RemovedSkills';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { SkillContents } from './SkillContents';
import { SkillImport } from './SkillImport';
import { SkillOrigin } from './SkillOrigin';

const keyOf = ({ kind, scope, name }: InventoryItem) => `${kind}:${scope}:${name}`;

export function SkillsView({ projectId }: { projectId: string }) {
  const [skills, reload] = useLoad(`skills:${projectId}`, () => api.skills(projectId), {
    refreshOnFocus: true,
  });
  const [openKey, setOpenKey] = useState<string>();
  const [lastOpen, setLastOpen] = useState<string>();
  const [importing, setImporting] = useState(false);
  if (importing) {
    return (
      <SkillImport
        projectId={projectId}
        onClose={() => setImporting(false)}
        onInstalled={(name) => {
          setImporting(false);
          setOpenKey(`SKILL:PROJECT:${name}`);
          reload();
        }}
      />
    );
  }
  return (
    <Loaded load={skills} waiting="Lendo as Skills…">
      {(data) => {
        const open = data.items.find((item) => keyOf(item) === openKey);
        return open ? (
          <InstalledSkill
            projectId={projectId}
            item={open}
            onClose={() => setOpenKey(undefined)}
            onRemoved={() => {
              setOpenKey(undefined);
              reload();
            }}
          />
        ) : (
          <SkillList
            projectId={projectId}
            skills={data}
            lastOpen={lastOpen}
            onOpen={(item) => {
              setOpenKey(keyOf(item));
              setLastOpen(keyOf(item));
            }}
            onImport={() => setImporting(true)}
            onRestored={reload}
          />
        );
      }}
    </Loaded>
  );
}

function SkillList({
  projectId,
  skills: { items, problems, personalIncluded },
  lastOpen,
  onOpen,
  onImport,
  onRestored,
}: {
  projectId: string;
  skills: Inventory;
  lastOpen: string | undefined;
  onOpen: (item: InventoryItem) => void;
  onImport: () => void;
  onRestored: () => void;
}) {
  return (
    <div className="@container overflow-y-auto pb-6">
      <div className="flex items-center justify-end border-b px-5 py-2">
        <Button variant="primary" onClick={onImport}>
          Importar do GitHub
        </Button>
      </div>
      {!personalIncluded && (
        <p className="border-b bg-rail px-5 py-3">
          Mostrando só as Skills do projeto. Para ver também as pessoais, inclua sua configuração
          pessoal em Pastas.
        </p>
      )}
      {problems.map(({ file, message }) => (
        <p key={file} className="border-b px-5 py-2.5 text-destructive">
          <span className="font-mono text-xs break-all">{file}</span>: {message}
        </p>
      ))}
      {items.length === 0 && (
        <p className="px-5 py-4 text-muted-foreground">
          Nenhuma Skill ou comando encontrado para este projeto.
        </p>
      )}
      <ul>
        {items.map((item) => (
          <li key={keyOf(item)} className="border-b">
            <button
              type="button"
              // Ao voltar, o teclado continua de onde estava.
              autoFocus={keyOf(item) === lastOpen}
              onClick={() => onOpen(item)}
              className={cn(scopedRow.row, 'w-full text-left transition-colors hover:bg-hover')}
            >
              <span className={scopedRow.name}>
                {item.name}
                {item.kind === 'COMMAND' && (
                  <span className="ml-2 text-sm font-normal text-muted-foreground">comando</span>
                )}
              </span>
              <span className="text-sm text-muted-foreground">{scopeLabels[item.scope]}</span>
              <span
                className={cn(
                  'text-sm',
                  item.status === 'ACTIVE' ? 'font-medium text-primary' : 'text-muted-foreground',
                )}
              >
                {statusLabels[item.status]}
              </span>
              <span className="col-span-full line-clamp-2 text-sm text-muted-foreground">
                {item.values[0] ?? 'Sem descrição.'}
              </span>
              {item.note !== null && <span className="col-span-full text-sm">{item.note}</span>}
            </button>
          </li>
        ))}
      </ul>
      <RemovedSkills projectId={projectId} onRestored={onRestored} />
    </div>
  );
}

function InstalledSkill({
  projectId,
  item,
  onClose,
  onRemoved,
}: {
  projectId: string;
  item: InventoryItem;
  onClose: () => void;
  onRemoved: () => void;
}) {
  const key = `${projectId}:${keyOf(item)}`;
  const [details] = useLoad(`skill:${key}`, () => api.skillDetails(projectId, item));
  return (
    <>
      <div className="flex min-h-[46px] shrink-0 items-center gap-2 border-b px-5 py-2">
        <FocusedHeading>{item.name}</FocusedHeading>
        <Button onClick={onClose}>Voltar</Button>
      </div>
      <div className="overflow-y-auto pb-6">
        <div className="px-5 pt-4">
          {item.values[0] && <p className="max-w-[75ch] select-text">{item.values[0]}</p>}
          <p className="mt-1 text-sm text-muted-foreground">
            {scopeLabels[item.scope]}, {statusLabels[item.status].toLowerCase()}
            {item.note !== null && `. ${item.note}`}
          </p>
          <p className="font-mono text-xs break-all text-muted-foreground select-text">
            {item.file}
          </p>
        </div>
        <Loaded load={details} waiting="Inspecionando a Skill…">
          {(data) => (
            <>
              {data.origin && (
                <SkillOrigin
                  name={item.name}
                  origin={data.origin}
                  onRemove={async () => {
                    await api.removeSkill(projectId, item.name);
                    onRemoved();
                  }}
                />
              )}
              <SkillContents
                details={data}
                sourceKey={key}
                loadFile={(path) => api.skillFile(projectId, item, path)}
              />
            </>
          )}
        </Loaded>
      </div>
    </>
  );
}
