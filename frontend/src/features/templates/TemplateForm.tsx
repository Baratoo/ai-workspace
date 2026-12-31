import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { Field, inputClass } from '@/components/ui/field';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { api, type EnvironmentItem } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { ItemList } from './ItemList';
import { ProjectSelect } from './ProjectSelect';

/** Cria um template ou, com `current`, altera o nome e a descrição. */
export function TemplateForm({
  current,
  onClose,
  onSaved,
}: {
  current?: { id: string; name: string; description: string };
  onClose: () => void;
  onSaved: (id: string) => void;
}) {
  const [name, setName] = useState(current?.name ?? '');
  const [description, setDescription] = useState(current?.description ?? '');
  const [projectId, setProjectId] = useState<string>();
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  async function save() {
    setBusy(true);
    setError(undefined);
    try {
      if (current) {
        await api.describeTemplate(current.id, name, description);
        onSaved(current.id);
      } else {
        const { id } = await api.createTemplate({
          name,
          description,
          ...(projectId !== undefined && { projectId, items: [...selected] }),
        });
        onSaved(id);
      }
    } catch (failure) {
      setError((failure as Error).message);
      setBusy(false);
    }
  }

  return (
    <form
      className="flex min-h-0 flex-1 flex-col"
      onSubmit={(event) => {
        event.preventDefault();
        void save();
      }}
    >
      <Toolbar>
        <FocusedHeading>{current ? 'Renomear template' : 'Novo template'}</FocusedHeading>
        <Button disabled={busy} onClick={onClose}>
          Cancelar
        </Button>
        <Button type="submit" variant="primary" disabled={busy || name.trim() === ''}>
          {current ? 'Salvar' : 'Criar'}
        </Button>
      </Toolbar>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      <div className="grid max-w-[640px] gap-3 px-5 py-3">
        <Field label="Nome">
          {(ids) => (
            <input
              {...ids}
              maxLength={80}
              value={name}
              onChange={(event) => setName(event.target.value)}
              className={inputClass}
            />
          )}
        </Field>
        <Field label="Descrição">
          {(ids) => (
            <input
              {...ids}
              maxLength={500}
              value={description}
              onChange={(event) => setDescription(event.target.value)}
              className={inputClass}
            />
          )}
        </Field>
        {!current && (
          <ProjectSelect
            label="Copiar de"
            empty="Nenhum projeto, começar vazio"
            value={projectId}
            onChange={(id) => {
              setProjectId(id);
              setSelected(new Set());
            }}
          />
        )}
      </div>
      {projectId !== undefined && (
        <ProjectItems
          key={projectId}
          projectId={projectId}
          selected={selected}
          onSelect={setSelected}
        />
      )}
    </form>
  );
}

/** O que um projeto tem para guardar. Tudo começa marcado, porque o comum é levar o conjunto. */
export function ProjectItems({
  projectId,
  selected,
  onSelect,
}: {
  projectId: string;
  selected: ReadonlySet<string>;
  onSelect: (selected: ReadonlySet<string>) => void;
}) {
  const [items] = useLoad(`environment:${projectId}`, async () => {
    const found = await api.environment(projectId);
    onSelect(new Set(found.filter(({ problem }) => problem === null).map(({ id }) => id)));
    return found;
  });
  return (
    <div
      role="region"
      aria-label="Itens"
      tabIndex={0}
      className="min-h-0 overflow-y-auto border-t pb-6"
    >
      <Loaded load={items} waiting="Lendo o projeto…">
        {(data: EnvironmentItem[]) =>
          data.length === 0 ? (
            <p className="px-5 py-4 text-muted-foreground">
              Este projeto não tem nada do Claude Code para guardar.
            </p>
          ) : (
            <ItemList items={data} selected={selected} onSelect={onSelect} />
          )
        }
      </Loaded>
    </div>
  );
}
