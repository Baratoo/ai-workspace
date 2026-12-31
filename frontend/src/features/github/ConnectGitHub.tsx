import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage } from '@/components/ui/feedback';
import { Field, inputClass } from '@/components/ui/field';
import type { GitHubState } from '@/lib/desktop';
import { formatTime } from '@/lib/format';

/** Página de cadastro do GitHub com as permissões já marcadas, todas só de leitura. */
const REGISTER_URL =
  'https://github.com/settings/apps/new?' +
  new URLSearchParams({
    description: 'Consultas do AI Workspace, só leitura',
    url: 'https://github.com',
    public: 'false',
    webhook_active: 'false',
    metadata: 'read',
    contents: 'read',
    pull_requests: 'read',
    issues: 'read',
    checks: 'read',
    statuses: 'read',
    actions: 'read',
  }).toString();
const APPS_URL = 'https://github.com/settings/apps';
const DEVICE_URL = 'https://github.com/login/device';

const open = (url: string) => void window.desktop.openGitHub(url);

export function ConnectGitHub({ state }: { state: Exclude<GitHubState, { status: 'connected' }> }) {
  return state.status === 'pending' ? (
    <Pending userCode={state.userCode} expiresAt={state.expiresAt} />
  ) : (
    <Connect clientId={state.clientId} message={state.message} />
  );
}

function Connect({ clientId, message }: { clientId: string | null; message: string | null }) {
  const [busy, setBusy] = useState(false);
  return (
    <div className="max-w-[68ch] px-5 py-4">
      <p>
        Conecte sua conta para ver repositórios privados, Pull Requests, issues e execuções, e para
        importar Skills privadas. O acesso é só de leitura e fica cifrado neste computador.
      </p>
      <details className="mt-4" open={clientId === null}>
        <summary className="font-medium">Primeira vez: cadastrar o seu GitHub App</summary>
        <ol className="mt-2 list-decimal space-y-2 pl-5">
          <li>
            Abra o cadastro, que já vem com as permissões de leitura marcadas.
            <Button className="mt-1.5 flex" onClick={() => open(REGISTER_URL)}>
              Abrir cadastro no GitHub
            </Button>
          </li>
          <li>
            Em <b className="font-medium">GitHub App name</b>, escolha um nome que ninguém use, como
            “workspace” seguido do seu usuário.
          </li>
          <li>
            Marque <b className="font-medium">Enable Device Flow</b>. É a única opção que o link não
            preenche.
          </li>
          <li>
            Clique em <b className="font-medium">Create GitHub App</b> e copie o{' '}
            <b className="font-medium">Client ID</b>. Não gere segredo nem chave: o aplicativo não
            usa.
          </li>
          <li>
            No menu <b className="font-medium">Install App</b> da mesma página, instale-o na sua
            conta e escolha os repositórios que ele pode ler.
          </li>
        </ol>
      </details>
      <form
        className="mt-5 max-w-[420px]"
        onSubmit={(event) => {
          event.preventDefault();
          const value = String(new FormData(event.currentTarget).get('clientId')).trim();
          setBusy(true);
          void window.desktop.connectGitHub(value).finally(() => setBusy(false));
        }}
      >
        <Field label="Client ID" hint="Identifica o GitHub App. Não é uma senha.">
          {(ids) => (
            <input
              {...ids}
              name="clientId"
              required
              spellCheck={false}
              autoComplete="off"
              defaultValue={clientId ?? ''}
              placeholder="Iv23…"
              className={`${inputClass} font-mono text-xs`}
            />
          )}
        </Field>
        {message !== null && !busy && <ErrorMessage className="mt-2">{message}</ErrorMessage>}
        <div className="mt-3 flex gap-2">
          <Button type="submit" variant="primary" disabled={busy}>
            {busy ? 'Pedindo o código…' : 'Conectar'}
          </Button>
          <Button onClick={() => open(APPS_URL)}>Ver meus GitHub Apps</Button>
        </div>
      </form>
    </div>
  );
}

function Pending({ userCode, expiresAt }: { userCode: string; expiresAt: string }) {
  return (
    <div className="max-w-[68ch] px-5 py-4">
      <p>Abra a página do GitHub e digite este código:</p>
      <p
        aria-label="Código de login"
        className="my-3 font-mono text-lg font-semibold tracking-widest select-text"
      >
        {userCode}
      </p>
      <div className="flex gap-2">
        <Button autoFocus variant="primary" onClick={() => open(DEVICE_URL)}>
          Abrir página do GitHub
        </Button>
        <Button onClick={() => void window.desktop.cancelGitHub()}>Cancelar</Button>
      </div>
      <p role="status" className="mt-3 text-muted-foreground">
        Esperando a sua confirmação. O código vale até as {formatTime(expiresAt)}.
      </p>
      <p className="mt-1 text-sm text-muted-foreground">
        Só digite o código se foi você que pediu, agora, neste aplicativo.
      </p>
    </div>
  );
}
