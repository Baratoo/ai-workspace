import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Field, inputClass, Select } from '@/components/ui/field';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import type { Fields, Hook, HookRef, Hooks, Target } from '@/lib/api';
import type { Scope } from '@/lib/desktop';
import { cn } from '@/lib/utils';
import { FilePicker } from './FilePicker';
import { hookTypes } from './hook-types';
import { fromPairs, KEEPS_HIDDEN, toLines, toPairs } from './lines';

type FieldKind = 'text' | 'long' | 'lines' | 'pairs' | 'number' | 'boolean' | string[];

interface HookField {
  key: string;
  label: string;
  hint?: string;
  kind: FieldKind;
}

/** Campos documentados em code.claude.com/docs/en/hooks. */
const onFailure: HookField = {
  key: 'onFailure',
  label: 'Se falhar',
  kind: ['continue', 'block'],
};
const model: HookField = { key: 'model', label: 'Modelo', kind: 'text' };
const prompt: HookField = { key: 'prompt', label: 'Instrução', kind: 'long' };
const fieldsByType: Record<string, HookField[]> = {
  command: [
    { key: 'command', label: 'Comando', kind: 'long' },
    {
      key: 'args',
      label: 'Argumentos',
      hint: 'Um por linha. Com eles, o programa roda sem shell.',
      kind: 'lines',
    },
    { key: 'shell', label: 'Shell', kind: ['bash', 'powershell'] },
    onFailure,
    { key: 'async', label: 'Não esperar terminar', kind: 'boolean' },
  ],
  http: [
    { key: 'url', label: 'Endereço', kind: 'text' },
    {
      key: 'headers',
      label: 'Cabeçalhos',
      hint: 'Um por linha: Nome=valor. Para segredos, use ${VARIAVEL}.',
      kind: 'pairs',
    },
    {
      key: 'allowedEnvVars',
      label: 'Variáveis permitidas nos cabeçalhos',
      hint: 'Uma por linha.',
      kind: 'lines',
    },
    onFailure,
  ],
  mcp_tool: [
    { key: 'server', label: 'Servidor MCP', kind: 'text' },
    { key: 'tool', label: 'Ferramenta', kind: 'text' },
    onFailure,
  ],
  prompt: [prompt, model],
  agent: [prompt, model],
};
const common: HookField[] = [
  {
    key: 'if',
    label: 'Só se',
    hint: 'Regra de permissão. Exemplo: Bash(git *)',
    kind: 'text',
  },
  { key: 'timeout', label: 'Tempo máximo, em segundos', kind: 'number' },
  { key: 'statusMessage', label: 'Mensagem enquanto roda', kind: 'text' },
];

const show = (kind: FieldKind, value: unknown): string =>
  value === undefined || value === null
    ? ''
    : kind === 'pairs'
      ? fromPairs(value)
      : Array.isArray(value)
        ? value.join('\n')
        : String(value);

function read(kind: FieldKind, text: string): unknown {
  if (text.trim() === '') return null;
  if (kind === 'lines') return toLines(text);
  if (kind === 'pairs') return toPairs(text);
  if (kind === 'number') return Number(text);
  if (kind === 'boolean') return text === 'true';
  return text;
}

export function HookForm({
  projectId,
  data: { files, events },
  hook,
  error,
  onClose,
  onPrepare,
}: {
  projectId: string;
  data: Hooks;
  hook: Hook | undefined;
  error: ReactNode;
  onClose: () => void;
  onPrepare: (body: {
    current: HookRef | null;
    target: Target;
    event: string;
    matcher: string;
    fields: Fields;
    baseHash: string | null;
  }) => void;
}) {
  const [scope, setScope] = useState<Scope>(hook?.ref.target.scope ?? 'LOCAL');
  const [event, setEvent] = useState(hook?.ref.event ?? 'PostToolUse');
  const [matcher, setMatcher] = useState(hook?.matcher ?? '');
  const [type, setType] = useState(String(hook?.fields['type'] ?? 'command'));
  // Só o que foi mexido vai no pedido; o resto fica como está no arquivo.
  const [changes, setChanges] = useState<Record<string, { kind: FieldKind; text: string }>>({});
  const fields = [...(fieldsByType[type] ?? []), ...common];
  const known = new Set(['type', ...fields.map(({ key }) => key)]);
  const others = Object.keys(hook?.fields ?? {}).filter((key) => !known.has(key));

  return (
    <form
      className="flex min-h-0 flex-1 flex-col"
      onSubmit={(submit) => {
        submit.preventDefault();
        const file = files.find(({ target }) => target.scope === scope)!;
        onPrepare({
          current: hook?.ref ?? null,
          target: scope === 'USER' ? { scope, projectId: null } : { scope, projectId },
          event,
          matcher,
          fields: {
            type,
            ...Object.fromEntries(
              fields.flatMap(({ key }) => {
                const change = changes[key];
                return change ? [[key, read(change.kind, change.text)]] : [];
              }),
            ),
          },
          baseHash: file.hash,
        });
      }}
    >
      <Toolbar>
        <FocusedHeading>{hook ? 'Editar hook' : 'Novo hook'}</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
        <Button type="submit" variant="primary">
          Revisar alterações
        </Button>
      </Toolbar>
      {error}
      <div className="@container overflow-y-auto">
        <div className="grid max-w-[760px] grid-cols-1 gap-x-6 gap-y-4 px-5 py-4 @xl:grid-cols-2">
          <FilePicker
            files={files}
            value={scope}
            disabled={hook !== undefined}
            onChange={setScope}
          />
          <Field label="Evento" hint="Quando o hook roda.">
            {(ids) => (
              <Select {...ids} value={event} onChange={({ target }) => setEvent(target.value)}>
                {[...new Set([event, ...events])].sort().map((name) => (
                  <option key={name}>{name}</option>
                ))}
              </Select>
            )}
          </Field>
          <Field
            label="Filtro"
            hint="Em eventos de ferramenta, o nome dela. Exemplo: Edit|Write. Vazio vale para tudo."
          >
            {(ids) => (
              <input
                {...ids}
                spellCheck={false}
                value={matcher}
                onChange={({ target }) => setMatcher(target.value)}
                className={inputClass}
              />
            )}
          </Field>
          <Field label="Tipo">
            {(ids) => (
              <Select {...ids} value={type} onChange={({ target }) => setType(target.value)}>
                {Object.entries(hookTypes).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          {fields.map(({ key, label, hint, kind }) => {
            const text = changes[key]?.text ?? show(kind, hook?.fields[key]);
            const change = (value: string) =>
              setChanges((current) => ({ ...current, [key]: { kind, text: value } }));
            const wide = kind === 'long' || kind === 'lines' || kind === 'pairs';
            return (
              <div key={`${type}:${key}`} className={cn(wide && 'col-span-full')}>
                <Field
                  label={label}
                  {...(hint !== undefined && {
                    hint: hook && kind === 'pairs' ? `${hint} ${KEEPS_HIDDEN}` : hint,
                  })}
                >
                  {(ids) =>
                    Array.isArray(kind) ? (
                      <Select {...ids} value={text} onChange={({ target }) => change(target.value)}>
                        <option value="">Padrão</option>
                        {kind.map((option) => (
                          <option key={option}>{option}</option>
                        ))}
                      </Select>
                    ) : kind === 'boolean' ? (
                      <input
                        {...ids}
                        type="checkbox"
                        className="size-4 accent-primary"
                        checked={text === 'true'}
                        onChange={({ target }) => change(target.checked ? 'true' : '')}
                      />
                    ) : wide ? (
                      <textarea
                        {...ids}
                        rows={kind === 'long' ? 3 : 2}
                        spellCheck={false}
                        value={text}
                        onChange={({ target }) => change(target.value)}
                        className={cn(inputClass, 'h-auto py-1.5 font-mono text-xs')}
                      />
                    ) : (
                      <input
                        {...ids}
                        type={kind === 'number' ? 'number' : 'text'}
                        spellCheck={false}
                        value={text}
                        onChange={({ target }) => change(target.value)}
                        className={inputClass}
                      />
                    )
                  }
                </Field>
              </div>
            );
          })}
          {others.length > 0 && (
            <p className="col-span-full text-sm text-muted-foreground">
              Outros campos, preservados: {others.join(', ')}.
            </p>
          )}
        </div>
      </div>
    </form>
  );
}
