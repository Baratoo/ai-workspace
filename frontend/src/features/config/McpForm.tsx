import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Field, inputClass, Select } from '@/components/ui/field';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import type { Fields, McpServer } from '@/lib/api';
import type { Scope } from '@/lib/desktop';
import { cn } from '@/lib/utils';
import { fromPairs, KEEPS_HIDDEN, toLines, toPairs } from './lines';

export interface ServerDraft {
  scope: Scope;
  name: string;
  fields: Fields;
}

interface Form {
  name: string;
  type: string;
  command: string;
  args: string;
  url: string;
  env: string;
  headers: string;
}

const empty: Form = {
  name: '',
  type: 'http',
  command: '',
  args: '',
  url: '',
  env: '',
  headers: '',
};

/** Exemplos da documentação oficial do Claude Code, com os segredos como variáveis. */
const templates: { label: string; values: Partial<Form> }[] = [
  { label: 'Notion', values: { name: 'notion', url: 'https://mcp.notion.com/mcp' } },
  { label: 'Sentry', values: { name: 'sentry', url: 'https://mcp.sentry.dev/mcp' } },
  {
    label: 'GitHub',
    values: {
      name: 'github',
      url: 'https://api.githubcopilot.com/mcp/',
      headers: 'Authorization=Bearer ${GITHUB_PAT}',
    },
  },
  {
    label: 'Banco de dados (DBHub)',
    values: {
      name: 'banco',
      type: 'stdio',
      command: 'npx',
      args: '-y\n@bytebase/dbhub\n--dsn\n${DATABASE_URL}',
    },
  },
];

export function McpForm({
  server,
  busy,
  error,
  onClose,
  onSubmit,
}: {
  server: McpServer | undefined;
  busy: boolean;
  error: ReactNode;
  onClose: () => void;
  onSubmit: (draft: ServerDraft) => void;
}) {
  const [scope, setScope] = useState<Scope>('PROJECT');
  const [form, setForm] = useState<Form>(() =>
    server
      ? {
          name: server.name,
          type: server.type,
          command: server.command,
          args: server.args.join('\n'),
          url: server.url,
          env: fromPairs(server.env),
          headers: fromPairs(server.headers),
        }
      : empty,
  );
  const set = (changes: Partial<Form>) => setForm((current) => ({ ...current, ...changes }));
  const local = form.type === 'stdio';

  const text = (key: keyof Form, label: string, hint?: string, long = false) => (
    <div className={cn(long && 'col-span-full')}>
      <Field label={label} {...(hint !== undefined && { hint })}>
        {(ids) =>
          long ? (
            <textarea
              {...ids}
              rows={3}
              spellCheck={false}
              value={form[key]}
              onChange={({ target }) => set({ [key]: target.value })}
              className={cn(inputClass, 'h-auto py-1.5 font-mono text-xs')}
            />
          ) : (
            <input
              {...ids}
              spellCheck={false}
              value={form[key]}
              onChange={({ target }) => set({ [key]: target.value })}
              className={inputClass}
            />
          )
        }
      </Field>
    </div>
  );

  return (
    <form
      className="flex min-h-0 flex-1 flex-col"
      onSubmit={(submit) => {
        submit.preventDefault();
        onSubmit({
          scope,
          name: form.name.trim(),
          fields: local
            ? {
                // Sem tipo já significa um programa local; só muda quem tinha outro.
                ...(server && server.type !== 'stdio' && { type: 'stdio' }),
                command: form.command,
                args: toLines(form.args),
                env: toPairs(form.env),
                url: null,
                headers: null,
              }
            : {
                type: form.type,
                url: form.url,
                headers: toPairs(form.headers),
                command: null,
                args: null,
                env: null,
              },
        });
      }}
    >
      <Toolbar>
        <FocusedHeading>{server ? `Editar ${server.name}` : 'Adicionar servidor'}</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
        <Button type="submit" variant="primary" disabled={busy}>
          {scope === 'PROJECT' ? 'Revisar alterações' : 'Adicionar…'}
        </Button>
      </Toolbar>
      {error}
      <div className="@container overflow-y-auto">
        <div className="grid max-w-[760px] grid-cols-1 gap-x-6 gap-y-4 px-5 py-4 @xl:grid-cols-2">
          {!server && (
            <>
              <Field label="Começar de um modelo">
                {(ids) => (
                  <Select
                    {...ids}
                    defaultValue=""
                    onChange={({ target }) => {
                      const template = templates.find(({ label }) => label === target.value);
                      setForm({ ...empty, ...template?.values });
                    }}
                  >
                    <option value="">Em branco</option>
                    {templates.map(({ label }) => (
                      <option key={label}>{label}</option>
                    ))}
                  </Select>
                )}
              </Field>
              <Field
                label="Onde vale"
                hint={
                  scope === 'PROJECT'
                    ? undefined
                    : 'Fica em ~/.claude.json. O próprio Claude Code grava, depois da sua confirmação.'
                }
              >
                {(ids) => (
                  <Select
                    {...ids}
                    value={scope}
                    onChange={({ target }) => setScope(target.value as Scope)}
                  >
                    <option value="PROJECT">todos do projeto, pelo Git (.mcp.json)</option>
                    <option value="LOCAL">só eu, neste projeto</option>
                    <option value="USER">só eu, em todos os projetos</option>
                  </Select>
                )}
              </Field>
            </>
          )}
          {text('name', 'Nome', 'Letras, números, hífen e sublinhado.')}
          <Field label="Tipo">
            {(ids) => (
              <Select
                {...ids}
                value={form.type}
                onChange={({ target }) => set({ type: target.value })}
              >
                <option value="http">Endereço na internet (http)</option>
                <option value="stdio">Programa neste computador (stdio)</option>
                <option value="sse">SSE, em desuso</option>
                <option value="ws">WebSocket</option>
              </Select>
            )}
          </Field>
          {local ? (
            <>
              {text('command', 'Programa', 'Exemplo: npx')}
              {text('args', 'Argumentos', 'Um por linha.', true)}
              {text(
                'env',
                'Variáveis para o programa',
                `Uma por linha: NOME=valor. Para segredos, use \${NOME}.${server ? ` ${KEEPS_HIDDEN}` : ''}`,
                true,
              )}
            </>
          ) : (
            <>
              {text('url', 'Endereço')}
              {text(
                'headers',
                'Cabeçalhos',
                `Um por linha: Nome=valor. Para segredos, use \${VARIAVEL}.${server ? ` ${KEEPS_HIDDEN}` : ''}`,
                true,
              )}
            </>
          )}
          {server && server.extra.length > 0 && (
            <p className="col-span-full text-sm text-muted-foreground">
              Outros campos, preservados: {server.extra.join(', ')}.
            </p>
          )}
        </div>
      </div>
    </form>
  );
}
