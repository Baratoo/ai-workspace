import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { TargetPicker } from '@/features/resources/TargetPicker';
import { scopeLabels, statusLabels } from '@/features/settings/labels';
import { api, type InventoryItem, type Mcp, type McpServer, type Target } from '@/lib/api';
import type { McpRequest } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';
import { McpForm, type ServerDraft } from './McpForm';
import { useReview } from './use-review';

type Mode =
  { name: 'list' } | { name: 'form'; server?: McpServer } | { name: 'copy'; server: McpServer };

/** Lê os servidores e confere, sem iniciar nenhum, o que falta no computador para eles. */
async function load(projectId: string) {
  const mcp = await api.mcp(projectId);
  const missing = await window.desktop.findMissing(
    [...new Set(mcp.servers.flatMap(({ variables }) => variables))],
    [...new Set(mcp.servers.map(({ command }) => command).filter(Boolean))],
  );
  return { ...mcp, missing };
}

export function McpView({ projectId }: { projectId: string }) {
  const [mcp, reload] = useLoad(`mcp:${projectId}`, () => load(projectId), {
    refreshOnFocus: true,
  });
  return (
    <Loaded load={mcp} waiting="Lendo os servidores…">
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
  data: Mcp & { missing: { variables: string[]; commands: string[] } };
  onChanged: () => void;
}) {
  const [mode, setMode] = useState<Mode>({ name: 'list' });
  const [result, setResult] = useState<{ name: string; text: string; failed: boolean }>();
  const [busy, setBusy] = useState(false);
  const { review, error, prepare, clear } = useReview(() => {
    setMode({ name: 'list' });
    onChanged();
  });
  const close = () => {
    clear();
    setResult(undefined);
    setMode({ name: 'list' });
  };
  const wrap = (content: ReactNode) => (
    <>
      {review}
      <div className={review ? 'hidden' : 'flex min-h-0 flex-1 flex-col'}>{content}</div>
    </>
  );

  /** Passa pelo diálogo nativo; o Claude Code é quem altera ou testa. */
  async function run(request: Omit<McpRequest, 'projectId'>) {
    setResult(undefined);
    setBusy(true);
    try {
      const answer = await window.desktop.runMcp({ projectId, ...request });
      if (answer.status === 'cancelled') return false;
      const failed = answer.status === 'rejected';
      setResult({
        name: request.name,
        text: answer.status === 'rejected' ? answer.message : answer.value,
        failed,
      });
      if (!failed && request.action !== 'check') onChanged();
      return !failed;
    } finally {
      setBusy(false);
    }
  }

  const notice = result && (
    <p
      role="status"
      className={`border-b px-5 py-2.5 whitespace-pre-line select-text ${result.failed ? 'text-destructive' : ''}`}
    >
      {result.name}: {result.text}
    </p>
  );

  if (mode.name === 'form') {
    return wrap(
      <McpForm
        server={mode.server}
        busy={busy}
        error={
          <>
            {error}
            {notice}
          </>
        }
        onClose={close}
        onSubmit={({ scope, name, fields }: ServerDraft) =>
          scope === 'PROJECT'
            ? void prepare(() =>
                api.planSaveServer({
                  projectId,
                  current: mode.server?.name ?? null,
                  name,
                  fields,
                  baseHash: data.hash,
                }),
              )
            : void run({ action: 'add', scope, name, fields }).then(
                (done) => done && setMode({ name: 'list' }),
              )
        }
      />,
    );
  }
  if (mode.name === 'copy') {
    return wrap(
      <CopyServer
        projectId={projectId}
        server={mode.server}
        error={error}
        onClose={close}
        onPrepare={(targetId, replace) =>
          void prepare(() => api.planCopyServer(projectId, mode.server.name, targetId, replace))
        }
      />,
    );
  }

  return wrap(
    <>
      <Toolbar>
        <h3 className="mr-auto font-medium">Servidores MCP</h3>
        <Button
          variant="primary"
          disabled={data.problem !== null}
          onClick={() => setMode({ name: 'form' })}
        >
          Adicionar servidor
        </Button>
      </Toolbar>
      {error}
      {notice}
      <div className="overflow-y-auto pb-6">
        {data.problem !== null && (
          <p className="border-b px-5 py-2.5 text-destructive">
            <span className="font-mono text-xs">.mcp.json</span>: {data.problem}
          </p>
        )}
        {data.items.length === 0 && (
          <p className="px-5 py-4 text-muted-foreground">
            Nenhum servidor configurado. Eles dão ao Claude acesso a bancos, serviços e outras
            ferramentas.
          </p>
        )}
        <ul>
          {data.items.map((item) => {
            const server =
              item.scope === 'PROJECT'
                ? data.servers.find(({ name }) => name === item.name)
                : undefined;
            return (
              <li
                key={`${item.scope}:${item.name}`}
                className="flex flex-wrap items-start gap-x-4 gap-y-2 border-b px-5 py-2.5"
              >
                <ServerInfo item={item} server={server} missing={data.missing} />
                <div className="flex flex-wrap gap-2">
                  {item.scope !== 'MANAGED' && (
                    <Button
                      disabled={busy}
                      onClick={() =>
                        void run({ action: 'check', scope: item.scope, name: item.name })
                      }
                    >
                      Testar…
                    </Button>
                  )}
                  {server && (
                    <>
                      <Button onClick={() => setMode({ name: 'form', server })}>Editar</Button>
                      <Button onClick={() => setMode({ name: 'copy', server })}>Copiar…</Button>
                    </>
                  )}
                  {item.scope !== 'MANAGED' && (
                    <Button
                      variant="destructive"
                      disabled={busy}
                      onClick={() =>
                        server
                          ? void prepare(() => api.planRemoveServer(projectId, server.name))
                          : void run({ action: 'remove', scope: item.scope, name: item.name })
                      }
                    >
                      Remover…
                    </Button>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
        <p className="max-w-[75ch] px-5 pt-4 text-sm text-muted-foreground">
          Nada é iniciado ao abrir esta tela. As variáveis e os programas são conferidos no ambiente
          em que o aplicativo foi aberto.
        </p>
      </div>
    </>,
  );
}

function ServerInfo({
  item,
  server,
  missing,
}: {
  item: InventoryItem;
  server: McpServer | undefined;
  missing: { variables: string[]; commands: string[] };
}) {
  const variables = server?.variables.filter((name) => missing.variables.includes(name)) ?? [];
  const problems = [
    ...(server?.problems ?? []),
    ...(server && missing.commands.includes(server.command)
      ? [`O programa ${server.command} não foi encontrado neste computador.`]
      : []),
    ...(variables.length > 0 ? [`Variáveis não definidas: ${variables.join(', ')}.`] : []),
  ];
  return (
    <div className="min-w-0 flex-1 basis-[280px]">
      <p className="font-medium">{item.name}</p>
      <p className="text-sm text-muted-foreground">
        {scopeLabels[item.scope]} · {statusLabels[item.status].toLowerCase()}
        {item.note !== null && `. ${item.note}`}
      </p>
      <p className="font-mono text-xs break-all text-muted-foreground select-text">
        {server
          ? server.url || [server.command, ...server.args].join(' ')
          : item.values.join(' · ')}
      </p>
      {problems.map((problem) => (
        <p key={problem} className="text-sm text-destructive">
          {problem}
        </p>
      ))}
      {server && server.literals.length > 0 && (
        <p className="text-sm">
          Valores escritos direto no arquivo, que pode ir para o Git: {server.literals.join(', ')}.
          Prefira {'${VARIAVEL}'}.
        </p>
      )}
    </div>
  );
}

function CopyServer({
  projectId,
  server,
  error,
  onClose,
  onPrepare,
}: {
  projectId: string;
  server: McpServer;
  error: ReactNode;
  onClose: () => void;
  onPrepare: (targetId: string, replace: boolean) => void;
}) {
  const [target, setTarget] = useState<Target>();
  const [replace, setReplace] = useState(false);
  return (
    <>
      <Toolbar>
        <FocusedHeading>Copiar {server.name}</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
      </Toolbar>
      {error}
      <div className="max-w-[420px] space-y-4 px-5 py-4">
        <TargetPicker
          label="Projeto de destino"
          value={target}
          exclude={{ scope: 'USER', projectId }}
          onChange={setTarget}
        />
        {server.literals.length > 0 && (
          <p className="text-sm text-muted-foreground">
            Os valores escritos no arquivo não são copiados: viram variáveis de ambiente.
          </p>
        )}
        <label className="flex items-start gap-2.5">
          <input
            type="checkbox"
            className="mt-0.5 size-4 accent-primary"
            checked={replace}
            onChange={(event) => setReplace(event.target.checked)}
          />
          Se já existir no destino, substituir
        </label>
        <Button
          variant="primary"
          disabled={!target?.projectId}
          onClick={() => target?.projectId && onPrepare(target.projectId, replace)}
        >
          Revisar cópia
        </Button>
      </div>
    </>
  );
}
