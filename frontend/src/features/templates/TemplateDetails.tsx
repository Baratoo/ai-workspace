import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ConfirmAction } from '@/components/ui/confirm-action';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { useReview } from '@/features/config/use-review';
import { api, type Template } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { ItemList } from './ItemList';
import { ProjectSelect } from './ProjectSelect';
import { ProjectItems, TemplateForm } from './TemplateForm';
import { TransferItems } from './TransferItems';

type Mode = 'view' | 'edit' | 'add' | 'apply';

export function TemplateDetails({
  id,
  onChanged,
  onRemoved,
}: {
  id: string;
  onChanged: () => void;
  onRemoved: () => void;
}) {
  const [template, reload] = useLoad(`template:${id}`, () => api.template(id));
  const [mode, setMode] = useState<Mode>('view');
  const [notice, setNotice] = useState<string>();

  function changed() {
    setMode('view');
    reload();
    onChanged();
  }

  function open(next: Mode) {
    setNotice(undefined);
    setMode(next);
  }

  return (
    <Loaded load={template} waiting="Lendo o template…">
      {(data) => (
        <>
          {/* O título visível destes painéis é de nível 3. */}
          {mode !== 'view' && <h2 className="sr-only">{data.name}</h2>}
          {mode === 'edit' ? (
            <TemplateForm current={data} onClose={() => setMode('view')} onSaved={changed} />
          ) : mode === 'add' ? (
            <AddItems template={data} onClose={() => setMode('view')} onSaved={changed} />
          ) : mode === 'apply' ? (
            <Apply
              template={data}
              onClose={() => setMode('view')}
              onApplied={() => {
                setNotice('Template aplicado. Para voltar atrás, use a linha do tempo.');
                setMode('view');
              }}
            />
          ) : (
            <Contents
              template={data}
              notice={notice}
              onNotice={setNotice}
              onOpen={open}
              onChanged={changed}
              onRemoved={onRemoved}
            />
          )}
        </>
      )}
    </Loaded>
  );
}

function Contents({
  template: { id, name, description, items },
  notice,
  onNotice,
  onOpen,
  onChanged,
  onRemoved,
}: {
  template: Template;
  notice: string | undefined;
  onNotice: (notice: string | undefined) => void;
  onOpen: (mode: Mode) => void;
  onChanged: () => void;
  onRemoved: () => void;
}) {
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [error, setError] = useState<string>();

  async function exportFile() {
    onNotice(undefined);
    setError(undefined);
    const answer = await window.desktop.exportTemplate(id, name);
    if (answer.status === 'rejected') setError(answer.message);
    if (answer.status === 'done') onNotice('Template exportado.');
  }

  async function removeItems() {
    setError(undefined);
    try {
      await api.removeTemplateItems(id, [...selected]);
      setSelected(new Set());
      onChanged();
    } catch (failure) {
      setError((failure as Error).message);
    }
  }

  return (
    <>
      <Toolbar>
        <h2 className="mr-auto truncate text-lg font-semibold">{name}</h2>
        <Button onClick={() => onOpen('edit')}>Renomear</Button>
        <Button onClick={() => void exportFile()}>Exportar…</Button>
        <Button onClick={() => onOpen('add')}>Acrescentar itens</Button>
        <Button variant="primary" disabled={items.length === 0} onClick={() => onOpen('apply')}>
          Aplicar
        </Button>
      </Toolbar>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      {notice !== undefined && (
        <p role="status" className="border-b bg-selected px-5 py-2.5">
          {notice}
        </p>
      )}
      <div className="overflow-y-auto pb-6">
        {description !== '' && <p className="max-w-[70ch] px-5 pt-3">{description}</p>}
        {items.length === 0 ? (
          <p className="px-5 py-4 text-muted-foreground">
            Este template está vazio. Acrescente itens de um projeto.
          </p>
        ) : (
          <ItemList items={items} selected={selected} onSelect={setSelected} />
        )}
        <div className="flex flex-wrap items-start gap-2 px-5 pt-4">
          {items.length > 0 && (
            <Button disabled={selected.size === 0} onClick={() => void removeItems()}>
              Tirar do template
            </Button>
          )}
          <ConfirmAction
            label="Apagar template"
            confirmLabel="Apagar"
            consequence={`${name} sai da Biblioteca e não pode ser recuperado. Os projetos em que ele foi aplicado não mudam.`}
            onConfirm={async () => {
              await api.removeTemplate(id);
              onRemoved();
            }}
          />
        </div>
      </div>
    </>
  );
}

function AddItems({
  template: { id, name },
  onClose,
  onSaved,
}: {
  template: Template;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [projectId, setProjectId] = useState<string>();
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();

  async function save() {
    setBusy(true);
    setError(undefined);
    try {
      await api.addTemplateItems(id, projectId!, [...selected]);
      onSaved();
    } catch (failure) {
      setError((failure as Error).message);
      setBusy(false);
    }
  }

  return (
    <>
      <Toolbar>
        <FocusedHeading>Acrescentar a {name}</FocusedHeading>
        <Button disabled={busy} onClick={onClose}>
          Cancelar
        </Button>
        <Button
          variant="primary"
          disabled={busy || projectId === undefined || selected.size === 0}
          onClick={() => void save()}
        >
          Acrescentar
        </Button>
      </Toolbar>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      <div className="max-w-[640px] px-5 py-3">
        <ProjectSelect
          label="Copiar de"
          value={projectId}
          onChange={(next) => {
            setProjectId(next);
            setSelected(new Set());
          }}
        />
        <p className="mt-1.5 text-sm text-muted-foreground">
          Um item que o template já tem é trocado pela versão do projeto.
        </p>
      </div>
      {projectId !== undefined && (
        <ProjectItems
          key={projectId}
          projectId={projectId}
          selected={selected}
          onSelect={setSelected}
        />
      )}
    </>
  );
}

function Apply({
  template: { id, name },
  onClose,
  onApplied,
}: {
  template: Template;
  onClose: () => void;
  onApplied: () => void;
}) {
  const [projectId, setProjectId] = useState<string>();
  const { review, error, prepare, clear } = useReview(onApplied);
  return (
    <>
      {review}
      <div hidden={Boolean(review)} className="contents">
        <Toolbar>
          <FocusedHeading>Aplicar {name}</FocusedHeading>
          <Button onClick={onClose}>Cancelar</Button>
        </Toolbar>
        <div className="border-b px-5 py-3">
          <div className="max-w-[600px]">
            <ProjectSelect
              label="Projeto"
              value={projectId}
              onChange={(next) => {
                clear();
                setProjectId(next);
              }}
            />
          </div>
        </div>
        {error}
        {projectId !== undefined && (
          <Differences
            key={projectId}
            id={id}
            projectId={projectId}
            onReview={(selection) => prepare(() => api.planApplyTemplate(id, projectId, selection))}
          />
        )}
      </div>
    </>
  );
}

function Differences({
  id,
  projectId,
  onReview,
}: {
  id: string;
  projectId: string;
  onReview: Parameters<typeof TransferItems>[0]['onReview'];
}) {
  const [items] = useLoad(`compare-template:${id}:${projectId}`, () =>
    api.compareTemplate(id, projectId),
  );
  return (
    <Loaded load={items} waiting="Comparando…">
      {(data) => <TransferItems items={data} onReview={onReview} />}
    </Loaded>
  );
}
