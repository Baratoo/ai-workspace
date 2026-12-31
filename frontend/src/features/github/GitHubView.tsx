import { useState } from 'react';
import { useNavigation } from '@/app/navigation';
import { Button } from '@/components/ui/button';
import { ConfirmAction } from '@/components/ui/confirm-action';
import { inputClass } from '@/components/ui/field';
import { ListColumn } from '@/components/ui/list-column';
import { api, type GitHubRepository } from '@/lib/api';
import { formatDate } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { ConnectGitHub } from './ConnectGitHub';
import { LimitNote, RepositoryPanel } from './RepositoryPanel';
import { useGitHub } from './use-github';

const INSTALLATIONS_URL = 'https://github.com/settings/installations';
const AUTHORIZATIONS_URL = 'https://github.com/settings/apps/authorizations';

const fullName = ({ owner, name }: GitHubRepository) => `${owner}/${name}`;

export function GitHubView() {
  const state = useGitHub();
  if (state?.status === 'connected') return <Connected key={state.login} login={state.login} />;
  return (
    <main className="overflow-y-auto">
      <header className="flex h-[52px] items-center border-b px-5">
        <h1 className="text-lg font-semibold">GitHub</h1>
      </header>
      {state && <ConnectGitHub state={state} />}
    </main>
  );
}

function Connected({ login }: { login: string }) {
  const { route, go } = useNavigation();
  const [page, setPage] = useState(1);
  const [filter, setFilter] = useState('');
  const [repositories] = useLoad(`repositories:${login}:${page}`, () =>
    api.gitHubRepositories(page),
  );
  const data = repositories.status === 'ready' ? repositories.data : undefined;
  const text = filter.trim().toLowerCase();
  const visible = data?.items.filter((item) => fullName(item).toLowerCase().includes(text)) ?? [];
  const chosen = route.view === 'github' ? route.repository : undefined;

  return (
    <div className="grid min-h-0 min-w-0 grid-cols-[216px_1fr] min-[1000px]:grid-cols-[264px_1fr]">
      <ListColumn
        title="GitHub"
        label="Repositórios"
        error={repositories.status === 'error' ? repositories.message : undefined}
        action={
          <Button
            aria-current={chosen === undefined || undefined}
            onClick={() => go({ view: 'github' })}
          >
            Conta
          </Button>
        }
      >
        <div className="border-b px-3 py-2.5">
          <input
            type="search"
            aria-label="Filtrar repositórios desta página"
            placeholder="Filtrar"
            value={filter}
            onChange={(event) => setFilter(event.target.value)}
            className={inputClass}
          />
        </div>
        {repositories.status === 'loading' && (
          <p role="status" className="delayed-notice px-4 py-3 text-muted-foreground">
            Consultando o GitHub…
          </p>
        )}
        <ul className="overflow-y-auto">
          {visible.map((item) => {
            const active = fullName(item) === chosen;
            return (
              <li key={fullName(item)}>
                <button
                  type="button"
                  aria-current={active || undefined}
                  title={fullName(item)}
                  onClick={() => go({ view: 'github', repository: fullName(item) })}
                  className={cn(
                    'block w-full px-4 py-2 text-left transition-colors',
                    active ? 'bg-selected' : 'hover:bg-hover',
                  )}
                >
                  <span className="block truncate font-medium">{item.name}</span>
                  <span className="block truncate text-xs text-muted-foreground">
                    {[
                      item.owner !== login && item.owner,
                      item.isPrivate ? 'privado' : 'público',
                      item.archived && 'arquivado',
                      item.pushedAt && formatDate(item.pushedAt),
                    ]
                      .filter(Boolean)
                      .join(', ')}
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
        {data && (page > 1 || data.more) && (
          <div className="flex gap-2 border-t px-3 py-2.5">
            <Button disabled={page === 1} onClick={() => setPage(page - 1)}>
              Anteriores
            </Button>
            <Button disabled={!data.more} onClick={() => setPage(page + 1)}>
              Próximos
            </Button>
          </div>
        )}
      </ListColumn>
      <main className="flex min-h-0 min-w-0 flex-col">
        <header className="flex h-[52px] shrink-0 items-center gap-2 border-b px-5">
          <h2 className="mr-auto truncate text-lg font-semibold">
            {chosen ?? `Conectado como ${login}`}
          </h2>
          {chosen !== undefined && (
            <Button onClick={() => void window.desktop.openGitHub(`https://github.com/${chosen}`)}>
              Abrir no GitHub
            </Button>
          )}
        </header>
        {chosen !== undefined ? (
          <RepositoryPanel key={chosen} repository={chosen} account={login} />
        ) : (
          <div className="overflow-y-auto py-4">
            <div className="max-w-[68ch] px-5">
              <p>
                {data?.items.length === 0
                  ? 'Nenhum repositório disponível. Instale o GitHub App nos repositórios que quer consultar.'
                  : 'Escolha um repositório na lista. Os privados só aparecem se o GitHub App estiver instalado neles.'}
              </p>
              <Button
                className="mt-3"
                onClick={() => void window.desktop.openGitHub(INSTALLATIONS_URL)}
              >
                Escolher repositórios no GitHub
              </Button>
              <h3 className="mt-6 font-medium">Encerrar a conexão</h3>
              <p className="mt-1 mb-2.5 text-muted-foreground">
                Desconectar apaga o acesso guardado neste computador. Para cancelar também a
                autorização, revogue o App no GitHub.
              </p>
              <div className="flex flex-wrap items-start gap-2">
                <ConfirmAction
                  label="Desconectar"
                  confirmLabel="Desconectar"
                  consequence="O acesso guardado neste computador será apagado. Os projetos não mudam."
                  onConfirm={() => window.desktop.disconnectGitHub()}
                />
                <Button onClick={() => void window.desktop.openGitHub(AUTHORIZATIONS_URL)}>
                  Revogar no GitHub
                </Button>
              </div>
            </div>
            <LimitNote limit={data?.limit ?? null} />
          </div>
        )}
      </main>
    </div>
  );
}
