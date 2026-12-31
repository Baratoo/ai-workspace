import { useDeferredValue, useMemo, useState } from 'react';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { api, type Inventory, type InventoryItem } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { scopeLabels, scopedRow, statusLabels } from './labels';
import { useAllowPersonalConfig } from './use-allow-personal-config';

const sections: { kind: InventoryItem['kind']; title: string; rule: string }[] = [
  { kind: 'INSTRUCTIONS', title: 'Instruções', rule: 'Todas são lidas, de cima para baixo.' },
  { kind: 'RULE', title: 'Regras', rule: 'Todas se somam às instruções.' },
  {
    kind: 'SETTING',
    title: 'Ajustes',
    rule: 'Organização vence local, que vence projeto, que vence pessoal. Listas se somam.',
  },
  { kind: 'HOOK', title: 'Hooks', rule: 'Os de todos os escopos se somam.' },
  { kind: 'SKILL', title: 'Skills', rule: 'A pessoal vence a do projeto.' },
  { kind: 'COMMAND', title: 'Comandos', rule: 'Uma Skill de mesmo nome vence o comando.' },
  { kind: 'AGENT', title: 'Subagents', rule: 'O do projeto vence o pessoal.' },
  { kind: 'MCP', title: 'Servidores MCP', rule: 'Local vence projeto, que vence pessoal.' },
  { kind: 'PLUGIN', title: 'Plugins', rule: 'Seguem a ordem dos ajustes.' },
  { kind: 'OUTPUT_STYLE', title: 'Estilos de saída', rule: 'O do projeto vence o pessoal.' },
  { kind: 'WORKFLOW', title: 'Workflows', rule: 'O do projeto vence o pessoal.' },
];

export function InventoryView({ projectId }: { projectId: string }) {
  const [inventory, reload] = useLoad(`inventory:${projectId}`, () => api.inventory(projectId), {
    refreshOnFocus: true,
  });
  return (
    <Loaded load={inventory} waiting="Lendo as configurações…">
      {(data) => <InventoryContent inventory={data} onPersonalAllowed={reload} />}
    </Loaded>
  );
}

function InventoryContent({
  inventory: { items, problems, personalIncluded },
  onPersonalAllowed,
}: {
  inventory: Inventory;
  onPersonalAllowed: () => void;
}) {
  const [query, setQuery] = useState('');
  const deferredQuery = useDeferredValue(query);
  const { allow, error } = useAllowPersonalConfig(onPersonalAllowed);
  const visible = useMemo(() => groupByKind(items, deferredQuery), [items, deferredQuery]);

  return (
    <div className="@container overflow-y-auto pb-6">
      {!personalIncluded && (
        <div className="border-b bg-rail px-5 py-3">
          <div className="flex items-center justify-between gap-4">
            <p>
              Sua configuração pessoal não está incluída, então o que vale de fato pode ser
              diferente.
            </p>
            <Button onClick={() => void allow()}>Incluir…</Button>
          </div>
          {error}
        </div>
      )}
      {problems.length > 0 && (
        <section aria-label="Arquivos com problema" className="border-b px-5 py-3">
          <h3 className="font-medium text-destructive">Arquivos que não puderam ser usados</h3>
          <ul className="mt-1">
            {problems.map(({ file, message }) => (
              <li key={file + message}>
                <span className="font-mono text-xs break-all select-text">{file}</span>: {message}
              </li>
            ))}
          </ul>
        </section>
      )}
      <div className="px-5 pt-4">
        <input
          type="search"
          aria-label="Filtrar configurações"
          placeholder="Filtrar por nome, valor ou arquivo"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          className="h-[30px] w-full max-w-[360px] rounded-md border bg-transparent px-2.5 text-sm placeholder:text-muted-foreground"
        />
      </div>
      {items.length === 0 && (
        <p className="px-5 pt-4 text-muted-foreground">
          Nenhuma configuração do Claude Code encontrada.
        </p>
      )}
      {items.length > 0 && visible.size === 0 && (
        <p className="px-5 pt-4 text-muted-foreground">Nada corresponde ao filtro.</p>
      )}
      {sections.map(({ kind, title, rule }) => {
        const group = visible.get(kind);
        return (
          group && (
            <section key={kind} aria-label={title} className="mt-6">
              <h3 className="px-5 font-medium">
                {title}{' '}
                <span className="font-normal text-muted-foreground tabular-nums">
                  {group.length}
                </span>
              </h3>
              <p className="px-5 text-sm text-muted-foreground">{rule}</p>
              <ul className="mt-1.5 border-t">
                {group.map((item, index) => (
                  <Row key={`${item.file}:${item.name}:${index}`} item={item} />
                ))}
              </ul>
            </section>
          )
        );
      })}
      <p className="mt-6 max-w-[75ch] px-5 text-sm text-muted-foreground">
        Esta análise não inclui o conteúdo dos plugins, Skills da sua conta claude.ai, opções de
        linha de comando, nem políticas da organização enviadas pelo servidor. Pastas acima do
        projeto só entram se estiverem dentro de uma pasta que você autorizou.
      </p>
    </div>
  );
}

function Row({ item }: { item: InventoryItem }) {
  const { name, scope, file, status, values, note } = item;
  const inactive = status === 'OVERRIDDEN' || status === 'IGNORED';
  return (
    <li className={cn(scopedRow.row, 'border-b')}>
      <span className={cn(scopedRow.name, inactive && 'text-muted-foreground')}>{name}</span>
      <span className="text-sm text-muted-foreground">{scopeLabels[scope]}</span>
      <span
        className={cn(
          'text-sm',
          (status === 'ACTIVE' || status === 'COMBINED') && 'font-medium text-primary',
          inactive && 'text-muted-foreground',
        )}
      >
        {statusLabels[status]}
      </span>
      <div className="col-span-full min-w-0 text-sm text-muted-foreground select-text">
        <Values values={values} />
        {note !== null && <p className="text-foreground">{note}</p>}
        {file !== name && <p className="font-mono text-xs break-all">{file}</p>}
      </div>
    </li>
  );
}

function Values({ values }: { values: string[] }) {
  const [first, ...others] = values;
  if (first === undefined) return null;
  if (others.length === 0) return <p className="line-clamp-3 break-words">{first}</p>;
  if (others.length < 3) {
    return values.map((value, index) => (
      <p key={index} className="line-clamp-3 break-words">
        {value}
      </p>
    ));
  }
  return (
    <details>
      <summary className="w-fit rounded-sm hover:text-foreground">{values.length} itens</summary>
      <ul className="py-1 pl-4">
        {values.map((value, index) => (
          <li key={index} className="break-words">
            {value}
          </li>
        ))}
      </ul>
    </details>
  );
}

function groupByKind(items: InventoryItem[], query: string) {
  const text = query.trim().toLowerCase();
  const groups = new Map<InventoryItem['kind'], InventoryItem[]>();
  for (const item of items) {
    const matches =
      text === '' ||
      [item.name, item.file, ...item.values].some((value) => value.toLowerCase().includes(text));
    if (!matches) continue;
    const group = groups.get(item.kind);
    if (group) group.push(item);
    else groups.set(item.kind, [item]);
  }
  return groups;
}
