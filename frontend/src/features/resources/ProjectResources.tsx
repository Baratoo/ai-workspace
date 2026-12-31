import { useState } from 'react';
import { useNavigation } from '@/app/navigation';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { Toolbar } from '@/components/ui/toolbar';
import { scopeLabels, scopedRow, statusLabels } from '@/features/settings/labels';
import { api, type InventoryItem } from '@/lib/api';
import type { ResourceKind, ResourceRef } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { kinds } from './kinds';
import { RemovedSkills } from './RemovedSkills';
import { ResourceCreator } from './ResourceEditor';
import { ResourceDetails } from './ResourceDetails';
import { ResourceImport } from './ResourceImport';

/** O inventário traz o arquivo; dele sai o endereço para ler e alterar. */
export function refOf(item: InventoryItem, projectId: string): ResourceRef | undefined {
  const match = /^.*?\.claude\/(skills|agents|rules|commands)\/(.+)$/.exec(item.file);
  const kind = ({ skills: 'SKILL', agents: 'AGENT', rules: 'RULE', commands: 'COMMAND' } as const)[
    match?.[1] ?? ''
  ];
  // Pastas acima do projeto só são lidas: gravar nelas afetaria outros projetos.
  const above = item.scope === 'PROJECT' && !item.file.startsWith('.claude/');
  if (!kind || !match?.[2] || above) return undefined;
  return {
    kind,
    scope: item.scope,
    projectId: item.scope === 'PROJECT' ? projectId : null,
    path: kind === 'SKILL' ? match[2].replace(/\/SKILL\.md$/, '') : match[2],
  };
}

const sameRef = (a: ResourceRef | undefined, b: ResourceRef | undefined) =>
  a?.kind === b?.kind && a?.scope === b?.scope && a?.path === b?.path;

/** Recursos de um tipo que valem no projeto, com o que vence quando o nome se repete. */
export function ProjectResources({ projectId, kind }: { projectId: string; kind: ResourceKind }) {
  const { route, go } = useNavigation();
  const [inventory, reload] = useLoad(`inventory:${projectId}`, () => api.inventory(projectId), {
    refreshOnFocus: true,
  });
  const [mode, setMode] = useState<'list' | 'create' | 'import'>('list');
  const [lastOpen, setLastOpen] = useState<ResourceRef>();
  const info = kinds[kind];
  const open = route.view === 'projects' ? route.resource : undefined;
  const show = (resource?: ResourceRef) =>
    route.view === 'projects' &&
    go({
      view: 'projects',
      projectId,
      ...(route.tab && { tab: route.tab }),
      ...(route.section && { section: route.section }),
      ...(resource && { resource }),
    });
  const target = { scope: 'PROJECT', projectId } as const;

  if (mode === 'create') {
    return (
      <ResourceCreator
        target={{ kind, ...target }}
        onClose={() => setMode('list')}
        onCreated={(ref) => {
          setMode('list');
          reload();
          show(ref);
        }}
      />
    );
  }
  if (mode === 'import') {
    return (
      <ResourceImport
        kind={kind}
        target={target}
        onClose={() => setMode('list')}
        onInstalled={(ref) => {
          setMode('list');
          reload();
          if (ref.projectId === projectId || ref.scope === 'USER') show(ref);
        }}
      />
    );
  }

  return (
    <Loaded load={inventory} waiting="Lendo os recursos…">
      {({ items, problems, personalIncluded }) => {
        const shown = items.filter(
          (item) => item.kind === kind || (kind === 'SKILL' && item.kind === 'COMMAND'),
        );
        if (open) {
          const item = shown.find((candidate) => sameRef(refOf(candidate, projectId), open));
          return (
            <ResourceDetails
              key={`${open.kind}:${open.scope}:${open.path}`}
              resource={open}
              {...(item && {
                note: `${scopeLabels[item.scope]}, ${statusLabels[item.status].toLowerCase()}${item.note === null ? '' : `. ${item.note}`}`,
              })}
              onClose={() => show()}
              onChanged={(removed) => {
                reload();
                if (removed) show();
              }}
            />
          );
        }
        const folder = `${{ SKILL: 'skills', AGENT: 'agents', RULE: 'rules', COMMAND: 'commands' }[kind]}/`;
        return (
          <>
            <Toolbar>
              <h3 className="mr-auto font-medium">{info.plural}</h3>
              <Button onClick={() => setMode('import')}>Importar…</Button>
              <Button variant="primary" onClick={() => setMode('create')}>
                {info.create}
              </Button>
            </Toolbar>
            <div className="@container overflow-y-auto pb-6">
              {!personalIncluded && (
                <p className="border-b bg-rail px-5 py-3">
                  Mostrando só o que é do projeto. Para ver também o pessoal, inclua sua
                  configuração em Pastas.
                </p>
              )}
              {problems
                .filter(({ file }) => file.includes(folder))
                .map(({ file, message }) => (
                  <p key={file} className="border-b px-5 py-2.5 text-destructive">
                    <span className="font-mono text-xs break-all">{file}</span>: {message}
                  </p>
                ))}
              {shown.length === 0 && (
                <p className="px-5 py-4 text-muted-foreground">
                  Nada aqui ainda. Crie, importe, ou copie de outro projeto pela Biblioteca.
                </p>
              )}
              <ul>
                {shown.map((item) => {
                  const ref = refOf(item, projectId);
                  return (
                    <li key={`${item.kind}:${item.file}`} className="border-b">
                      <button
                        type="button"
                        // Ao voltar, o teclado continua de onde estava.
                        autoFocus={lastOpen !== undefined && sameRef(ref, lastOpen)}
                        disabled={!ref}
                        onClick={() => {
                          setLastOpen(ref);
                          show(ref);
                        }}
                        className={cn(
                          scopedRow.row,
                          'w-full text-left transition-colors enabled:hover:bg-hover',
                        )}
                      >
                        <span className={scopedRow.name}>
                          {item.name}
                          {item.kind === 'COMMAND' && (
                            <span className="ml-2 text-sm font-normal text-muted-foreground">
                              comando
                            </span>
                          )}
                        </span>
                        <span className="text-sm text-muted-foreground">
                          {scopeLabels[item.scope]}
                        </span>
                        <span
                          className={cn(
                            'text-sm',
                            item.status === 'ACTIVE' || item.status === 'COMBINED'
                              ? 'font-medium text-primary'
                              : 'text-muted-foreground',
                          )}
                        >
                          {statusLabels[item.status]}
                        </span>
                        <span className="col-span-full line-clamp-2 text-sm text-muted-foreground">
                          {item.values[0] ?? 'Sem descrição.'}
                        </span>
                        {item.note !== null && (
                          <span className="col-span-full text-sm">{item.note}</span>
                        )}
                      </button>
                    </li>
                  );
                })}
              </ul>
              {kind === 'SKILL' && <RemovedSkills projectId={projectId} onRestored={reload} />}
            </div>
          </>
        );
      }}
    </Loaded>
  );
}
