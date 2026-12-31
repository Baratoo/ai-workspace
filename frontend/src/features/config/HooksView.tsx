import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { TargetPicker } from '@/features/resources/TargetPicker';
import { scopeLabels } from '@/features/settings/labels';
import { api, type Hook, type Hooks, type Target } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { FileProblems } from './FilePicker';
import { HookForm } from './HookForm';
import { hookTypes } from './hook-types';
import { useReview } from './use-review';

/** O que o hook faz, em uma linha. */
const actionOf = ({ fields }: Hook) =>
  [
    fields['command'] ?? fields['url'] ?? fields['prompt'],
    fields['tool'] && `${String(fields['server'])}: ${String(fields['tool'])}`,
    ...(Array.isArray(fields['args']) ? fields['args'] : []),
  ]
    .filter(Boolean)
    .join(' ');

type Mode = { name: 'list' } | { name: 'form' | 'copy'; hook?: Hook };

export function HooksView({ projectId }: { projectId: string }) {
  const [hooks, reload] = useLoad(`hooks:${projectId}`, () => api.hooks(projectId), {
    refreshOnFocus: true,
  });
  return (
    <Loaded load={hooks} waiting="Lendo os hooks…">
      {(data) => <Content projectId={projectId} data={data} onChanged={reload} />}
    </Loaded>
  );
}

function Content({
  projectId,
  data,
  onChanged,
}: {
  projectId: string;
  data: Hooks;
  onChanged: () => void;
}) {
  const [mode, setMode] = useState<Mode>({ name: 'list' });
  const { review, error, prepare, clear } = useReview(() => {
    setMode({ name: 'list' });
    onChanged();
  });
  const close = () => {
    clear();
    setMode({ name: 'list' });
  };
  // O formulário continua montado atrás da revisão: cancelar não perde o que foi digitado.
  const wrap = (content: ReactNode) => (
    <>
      {review}
      <div className={review ? 'hidden' : 'flex min-h-0 flex-1 flex-col'}>{content}</div>
    </>
  );

  if (mode.name === 'form') {
    return wrap(
      <HookForm
        projectId={projectId}
        data={data}
        hook={mode.hook}
        error={error}
        onClose={close}
        onPrepare={(body) => void prepare(() => api.planSaveHook(body))}
      />,
    );
  }
  if (mode.name === 'copy' && mode.hook) {
    const { ref } = mode.hook;
    return wrap(
      <CopyHook
        source={ref.target}
        error={error}
        onClose={close}
        onPrepare={(target) => void prepare(() => api.planCopyHook(ref, target))}
      />,
    );
  }

  const events = [...new Set(data.hooks.map(({ ref }) => ref.event))];
  return wrap(
    <>
      <Toolbar>
        <h3 className="mr-auto font-medium">Hooks</h3>
        <Button variant="primary" onClick={() => setMode({ name: 'form' })}>
          Novo hook
        </Button>
      </Toolbar>
      {error}
      <div className="overflow-y-auto pb-6">
        <FileProblems files={data.files} />
        <p className="max-w-[75ch] px-5 pt-3 text-sm text-muted-foreground">
          O Claude Code roda os hooks sozinho quando o evento acontece, e os de todos os arquivos se
          somam. Este aplicativo nunca executa um hook.
        </p>
        {events.length === 0 && data.managed.length === 0 && (
          <p className="px-5 py-4 text-muted-foreground">Nenhum hook configurado.</p>
        )}
        {events.map((event) => (
          <section key={event} aria-label={event} className="mt-5">
            <h4 className="border-b px-5 pb-1.5 font-medium">{event}</h4>
            <ul>
              {data.hooks
                .filter(({ ref }) => ref.event === event)
                .map((hook) => (
                  <li
                    key={`${hook.ref.target.scope}:${hook.ref.group}:${hook.ref.index}`}
                    className="flex flex-wrap items-start gap-x-4 gap-y-2 border-b px-5 py-2.5"
                  >
                    <div className="min-w-0 flex-1 basis-[280px]">
                      <p className="font-mono text-xs break-all select-text">{actionOf(hook)}</p>
                      <p className="mt-0.5 text-sm text-muted-foreground">
                        {[
                          hookTypes[String(hook.fields['type'])] ?? 'Tipo desconhecido',
                          hook.matcher ? `só para ${hook.matcher}` : 'sempre',
                          scopeLabels[hook.ref.target.scope].toLowerCase(),
                        ].join(' · ')}
                      </p>
                      {hook.risks.map((risk) => (
                        <p key={risk} className="text-sm text-destructive">
                          {risk}
                        </p>
                      ))}
                      {hook.conflicts.length > 0 && (
                        <p className="text-sm">
                          Repetido em {hook.conflicts.join(', ')}: vai rodar mais de uma vez.
                        </p>
                      )}
                    </div>
                    <div className="flex gap-2">
                      <Button onClick={() => setMode({ name: 'form', hook })}>Editar</Button>
                      <Button onClick={() => setMode({ name: 'copy', hook })}>Copiar…</Button>
                      <Button
                        variant="destructive"
                        onClick={() => void prepare(() => api.planRemoveHook(hook.ref))}
                      >
                        Remover…
                      </Button>
                    </div>
                  </li>
                ))}
            </ul>
          </section>
        ))}
        {data.managed.length > 0 && (
          <section aria-label="Da organização" className="mt-5">
            <h4 className="border-b px-5 pb-1.5 font-medium">Da organização, só leitura</h4>
            <ul>
              {data.managed.map((item, index) => (
                <li key={index} className="border-b px-5 py-2.5">
                  <p>{item.name}</p>
                  <p className="font-mono text-xs break-all text-muted-foreground">
                    {item.values.join(' ')}
                  </p>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </>,
  );
}

function CopyHook({
  source,
  error,
  onClose,
  onPrepare,
}: {
  source: Target;
  error: ReactNode;
  onClose: () => void;
  onPrepare: (target: Target) => void;
}) {
  const [target, setTarget] = useState<Target>();
  return (
    <>
      <Toolbar>
        <FocusedHeading>Copiar hook</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
      </Toolbar>
      {error}
      <div className="max-w-[420px] space-y-4 px-5 py-4">
        <TargetPicker
          label="Destino"
          value={target}
          {...(source.scope !== 'LOCAL' && { exclude: source })}
          onChange={setTarget}
        />
        <Button variant="primary" disabled={!target} onClick={() => target && onPrepare(target)}>
          Revisar cópia
        </Button>
      </div>
    </>
  );
}
