import { useState } from 'react';
import { useNavigation } from '@/app/navigation';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { Select } from '@/components/ui/field';
import { api, type GitHubRemote } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { RepositoryPanel } from './RepositoryPanel';
import { accountKey, useGitHub } from './use-github';

const nameOf = ({ owner, name }: GitHubRemote) => `${owner}/${name}`;

/** O repositório do projeto no GitHub, encontrado pelo endereço remoto do Git. */
export function GitHubTab({ projectId }: { projectId: string }) {
  const { go } = useNavigation();
  const account = useGitHub();
  const [remotes] = useLoad(`remotes:${projectId}`, () => api.projectGitHub(projectId), {
    refreshOnFocus: true,
  });
  const [chosen, setChosen] = useState<string>();
  if (!account) return null;
  return (
    <Loaded load={remotes} waiting="Lendo os endereços remotos…">
      {(items) => {
        const remote = items.find((item) => nameOf(item) === chosen) ?? items[0];
        if (!remote) {
          return (
            <p className="px-5 py-4 text-muted-foreground">
              Este projeto não tem um endereço remoto do GitHub.
            </p>
          );
        }
        const repository = nameOf(remote);
        return (
          <>
            <div className="flex shrink-0 flex-wrap items-center gap-2 border-b px-5 py-2">
              {items.length > 1 ? (
                <Select
                  aria-label="Repositório"
                  value={repository}
                  onChange={(event) => setChosen(event.target.value)}
                  className="w-auto max-w-full"
                >
                  {items.map((item) => (
                    <option key={nameOf(item)} value={nameOf(item)}>
                      {nameOf(item)} ({item.remote})
                    </option>
                  ))}
                </Select>
              ) : (
                <span className="truncate font-medium select-text">{repository}</span>
              )}
              <span className="mr-auto text-sm text-muted-foreground">
                {account.status !== 'connected' && 'Sem conta, só repositórios públicos'}
              </span>
              {account.status !== 'connected' && (
                <Button onClick={() => go({ view: 'github' })}>Conectar conta</Button>
              )}
              <Button
                onClick={() => void window.desktop.openGitHub(`https://github.com/${repository}`)}
              >
                Abrir no GitHub
              </Button>
            </div>
            <RepositoryPanel
              key={repository}
              repository={repository}
              account={accountKey(account)}
            />
          </>
        );
      }}
    </Loaded>
  );
}
