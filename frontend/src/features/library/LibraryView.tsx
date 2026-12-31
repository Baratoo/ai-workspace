import { useMemo, useState } from 'react';
import { useNavigation } from '@/app/navigation';
import { Button } from '@/components/ui/button';
import { EmptyState, ErrorMessage } from '@/components/ui/feedback';
import { inputClass, Select } from '@/components/ui/field';
import { ListColumn } from '@/components/ui/list-column';
import { kinds } from '@/features/resources/kinds';
import { ResourceDetails } from '@/features/resources/ResourceDetails';
import { ResourceImport } from '@/features/resources/ResourceImport';
import { TemplatesView } from '@/features/templates/TemplatesView';
import { api, type ResourceItem } from '@/lib/api';
import type { ResourceKind } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { SkillSources } from './SkillSources';

/** Um recurso e todas as cópias dele, em qualquer projeto. */
interface Group {
  name: string;
  copies: ResourceItem[];
  labels: string[];
}

const TEMPLATES = 'TEMPLATE';

export function LibraryView() {
  const { route } = useNavigation();
  return route.view === 'library' && route.panel === 'templates' ? (
    <TemplatesView picker={<KindPicker value={TEMPLATES} />} />
  ) : (
    <ResourceLibrary />
  );
}

function KindPicker({
  value,
  onChange,
}: {
  value: ResourceKind | typeof TEMPLATES;
  onChange?: () => void;
}) {
  const { go } = useNavigation();
  return (
    <Select
      aria-label="Tipo de recurso"
      value={value}
      onChange={({ target }) => {
        onChange?.();
        go(
          target.value === TEMPLATES
            ? { view: 'library', panel: 'templates' }
            : { view: 'library', kind: target.value as ResourceKind },
        );
      }}
    >
      {(['SKILL', 'AGENT', 'RULE'] as const).map((option) => (
        <option key={option} value={option}>
          {kinds[option].plural}
        </option>
      ))}
      <option value={TEMPLATES}>Templates</option>
    </Select>
  );
}

function ResourceLibrary() {
  const { route, go } = useNavigation();
  const library = route.view === 'library' ? route : { view: 'library' as const };
  const kind: ResourceKind = library.kind ?? 'SKILL';
  const info = kinds[kind];
  const [items, reload] = useLoad(`library:${kind}`, () => api.resources(kind), {
    refreshOnFocus: true,
  });
  const [query, setQuery] = useState('');
  const [label, setLabel] = useState('');
  const [importing, setImporting] = useState<{ url?: string }>();

  const groups = useMemo(() => (items.status === 'ready' ? group(items.data) : []), [items]);
  const labels = [...new Set(groups.flatMap((item) => item.labels))].sort();
  const text = query.trim().toLowerCase();
  const visible = groups.filter(
    ({ name, copies, labels: own }) =>
      (label === '' || own.includes(label)) &&
      (text === '' ||
        name.toLowerCase().includes(text) ||
        copies.some(({ description }) => description?.toLowerCase().includes(text))),
  );
  const selected = visible.find(({ name }) => name === library.name) ?? visible[0];

  function select(name?: string) {
    setImporting(undefined);
    go({ view: 'library', kind, ...(name !== undefined && { name }) });
  }

  return (
    <div className="grid min-h-0 min-w-0 grid-cols-[216px_1fr] min-[1000px]:grid-cols-[264px_1fr]">
      <ListColumn
        title="Biblioteca"
        label={info.plural}
        error={items.status === 'error' ? items.message : undefined}
        action={
          <Button variant="primary" onClick={() => setImporting({})}>
            Importar
          </Button>
        }
      >
        <div className="space-y-1.5 border-b px-3 py-2.5">
          <KindPicker
            value={kind}
            onChange={() => {
              setLabel('');
              setImporting(undefined);
            }}
          />
          <input
            type="search"
            aria-label={`Filtrar ${info.plural}`}
            placeholder="Filtrar"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            className={inputClass}
          />
          {labels.length > 0 && (
            <Select
              aria-label="Categoria"
              value={label}
              onChange={(event) => setLabel(event.target.value)}
            >
              <option value="">Todas as categorias</option>
              {labels.map((name) => (
                <option key={name}>{name}</option>
              ))}
            </Select>
          )}
          {kind === 'SKILL' && (
            <Button
              className="w-full justify-center"
              aria-pressed={library.panel === 'sources'}
              onClick={() => {
                setImporting(undefined);
                go({ view: 'library', kind, panel: 'sources' });
              }}
            >
              Procurar no GitHub
            </Button>
          )}
        </div>
        <ul className="overflow-y-auto">
          {visible.map(({ name, copies }) => {
            const active = !importing && library.panel === undefined && name === selected?.name;
            return (
              <li key={name}>
                <button
                  type="button"
                  aria-current={active || undefined}
                  onClick={() => select(name)}
                  className={cn(
                    'block w-full px-4 py-2 text-left transition-colors',
                    active ? 'bg-selected' : 'hover:bg-hover',
                  )}
                >
                  <span className="block truncate font-medium">{name}</span>
                  <span className="block truncate text-xs text-muted-foreground">
                    {describeCopies(copies)}
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      </ListColumn>
      <main
        className={cn(
          'flex min-h-0 min-w-0 flex-col',
          (importing || library.panel === 'sources') && '[--toolbar:52px]',
        )}
      >
        {importing ? (
          <ResourceImport
            key={importing.url}
            kind={kind}
            {...(importing.url !== undefined && { initialUrl: importing.url })}
            onClose={() => setImporting(undefined)}
            onInstalled={(ref) => {
              reload();
              select(ref.path.replace(/\.md$/, ''));
            }}
          />
        ) : library.panel === 'sources' ? (
          <SkillSources onOpen={(url) => setImporting({ url })} />
        ) : selected ? (
          <GroupDetails key={selected.name} kind={kind} group={selected} onChanged={reload} />
        ) : (
          items.status === 'ready' && (
            <EmptyState title={text || label ? 'Nada corresponde ao filtro' : `Sem ${info.plural}`}>
              <p>
                {text || label
                  ? 'Tente outro nome ou outra categoria.'
                  : 'Aqui aparecem as de todos os seus projetos. Importe uma, ou crie em um projeto.'}
              </p>
            </EmptyState>
          )
        )}
      </main>
    </div>
  );
}

function GroupDetails({
  kind,
  group: { name, copies, labels },
  onChanged,
}: {
  kind: ResourceKind;
  group: Group;
  onChanged: () => void;
}) {
  const [chosen, setChosen] = useState<string>();
  const keyOf = (item: ResourceItem) => `${item.scope}:${item.projectId}:${item.path}`;
  const selected = copies.find((item) => keyOf(item) === chosen) ?? copies[0]!;
  const versions = [...new Set(copies.map(({ fingerprint }) => fingerprint))];

  return (
    <>
      <header className="flex min-h-[52px] shrink-0 items-center gap-2 border-b px-5">
        <h2 className="mr-auto truncate text-lg font-semibold">{name}</h2>
        <Labels kind={kind} name={name} labels={labels} onChanged={onChanged} />
      </header>
      {copies.length > 1 && (
        <div className="max-h-[132px] shrink-0 overflow-y-auto border-b py-1.5">
          <ul aria-label="Onde é usada">
            {copies.map((item) => (
              <li key={keyOf(item)}>
                <button
                  type="button"
                  aria-current={item === selected || undefined}
                  onClick={() => setChosen(keyOf(item))}
                  className={cn(
                    'flex min-h-[29px] w-full items-center gap-3 px-5 text-left transition-colors',
                    item === selected ? 'bg-selected' : 'hover:bg-hover',
                  )}
                >
                  <span className="truncate">{item.projectName ?? 'Pessoal'}</span>
                  <span className="ml-auto shrink-0 text-sm text-muted-foreground">
                    {[
                      item.imported && 'importada',
                      versions.length > 1 && `versão ${versions.indexOf(item.fingerprint) + 1}`,
                    ]
                      .filter(Boolean)
                      .join(', ')}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}
      <ResourceDetails
        key={keyOf(selected)}
        resource={selected}
        heading={selected.projectName ?? 'Pessoal, em todos os projetos'}
        note={
          versions.length > 1
            ? `Há ${versions.length} versões diferentes entre os projetos.`
            : copies.length > 1
              ? 'Todas as cópias são iguais.'
              : ''
        }
        onChanged={onChanged}
      />
    </>
  );
}

function Labels({
  kind,
  name,
  labels,
  onChanged,
}: {
  kind: ResourceKind;
  name: string;
  labels: string[];
  onChanged: () => void;
}) {
  const [editing, setEditing] = useState(false);
  const [error, setError] = useState<string>();
  if (!editing) {
    return (
      <Button onClick={() => setEditing(true)}>
        {labels.length > 0 ? labels.join(', ') : 'Categorias…'}
      </Button>
    );
  }
  return (
    <form
      className="flex items-center gap-2"
      onSubmit={(event) => {
        event.preventDefault();
        const next = String(new FormData(event.currentTarget).get('labels'))
          .split(',')
          .map((item) => item.trim())
          .filter(Boolean);
        api.setLabels(kind, name, next).then(
          () => {
            setEditing(false);
            onChanged();
          },
          (failure: Error) => setError(failure.message),
        );
      }}
    >
      {error !== undefined && <ErrorMessage>{error}</ErrorMessage>}
      <input
        name="labels"
        autoFocus
        aria-label="Categorias, separadas por vírgula"
        placeholder="banco, revisão"
        defaultValue={labels.join(', ')}
        onKeyDown={(event) => event.key === 'Escape' && setEditing(false)}
        className={cn(inputClass, 'w-[200px]')}
      />
      <Button type="submit">Salvar</Button>
    </form>
  );
}

function describeCopies(copies: ResourceItem[]): string {
  const personal = copies.some(({ scope }) => scope === 'USER');
  const projects = copies.filter(({ scope }) => scope !== 'USER');
  return [
    personal && 'pessoal',
    projects.length > 0 &&
      (projects.length === 1 ? projects[0]!.projectName : `${projects.length} projetos`),
  ]
    .filter(Boolean)
    .join(' e ');
}

function group(items: ResourceItem[]): Group[] {
  const groups = new Map<string, Group>();
  for (const item of items) {
    const key = item.name.toLowerCase();
    const known = groups.get(key);
    if (known) known.copies.push(item);
    else groups.set(key, { name: item.name, copies: [item], labels: item.labels });
  }
  return [...groups.values()].sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'));
}
