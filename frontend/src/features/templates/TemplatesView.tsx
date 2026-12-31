import { useState, type ReactNode } from 'react';
import { useNavigation } from '@/app/navigation';
import { Button } from '@/components/ui/button';
import { EmptyState, ErrorMessage, Loaded } from '@/components/ui/feedback';
import { ListColumn } from '@/components/ui/list-column';
import { api } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { count } from './items';
import { TemplateDetails } from './TemplateDetails';
import { TemplateForm } from './TemplateForm';

/** Ambientes guardados para reutilizar. `picker` troca o tipo mostrado na Biblioteca. */
export function TemplatesView({ picker }: { picker: ReactNode }) {
  const { route, go } = useNavigation();
  const chosen = route.view === 'library' ? route.template : undefined;
  const [templates, reload] = useLoad('templates', api.templates, { refreshOnFocus: true });
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string>();
  const items = templates.status === 'ready' ? templates.data : [];
  const selected = items.find(({ id }) => id === chosen) ?? items[0];

  function open(template?: string) {
    setCreating(false);
    go({ view: 'library', panel: 'templates', ...(template !== undefined && { template }) });
  }

  async function importFile() {
    setError(undefined);
    const answer = await window.desktop.importTemplate();
    if (answer.status === 'rejected') setError(answer.message);
    if (answer.status === 'done') {
      reload();
      open(answer.value.id);
    }
  }

  return (
    <div className="grid min-h-0 min-w-0 grid-cols-[216px_1fr] min-[1000px]:grid-cols-[264px_1fr]">
      <ListColumn
        title="Biblioteca"
        label="Templates"
        error={templates.status === 'error' ? templates.message : undefined}
        action={
          <Button variant="primary" onClick={() => setCreating(true)}>
            Novo
          </Button>
        }
      >
        <div className="space-y-1.5 border-b px-3 py-2.5">
          {picker}
          <Button className="w-full justify-center" onClick={() => void importFile()}>
            Importar arquivo…
          </Button>
          {error !== undefined && <ErrorMessage className="text-sm">{error}</ErrorMessage>}
        </div>
        <ul className="overflow-y-auto">
          {items.map(({ id, name, items: total }) => {
            const active = !creating && id === selected?.id;
            return (
              <li key={id}>
                <button
                  type="button"
                  aria-current={active || undefined}
                  onClick={() => open(id)}
                  className={cn(
                    'block w-full px-4 py-2 text-left transition-colors',
                    active ? 'bg-selected' : 'hover:bg-hover',
                  )}
                >
                  <span className="block truncate font-medium">{name}</span>
                  <span className="block truncate text-xs text-muted-foreground">
                    {count(total)}
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      </ListColumn>
      <main className="@container flex min-h-0 min-w-0 flex-col [--toolbar:52px]">
        {creating ? (
          <>
            <h2 className="sr-only">Templates</h2>
            <TemplateForm
              onClose={() => setCreating(false)}
              onSaved={(id) => {
                reload();
                open(id);
              }}
            />
          </>
        ) : (
          <Loaded load={templates} waiting="Lendo os templates…">
            {() =>
              selected ? (
                <TemplateDetails
                  key={selected.id}
                  id={selected.id}
                  onChanged={reload}
                  onRemoved={() => {
                    reload();
                    open();
                  }}
                />
              ) : (
                <EmptyState title="Sem templates">
                  <p>
                    Um template guarda instruções, rules, Skills, subagents, hooks, permissões,
                    ajustes e servidores MCP para usar em outros projetos. Crie um a partir de um
                    projeto que já está do seu jeito.
                  </p>
                </EmptyState>
              )
            }
          </Loaded>
        )}
      </main>
    </div>
  );
}
