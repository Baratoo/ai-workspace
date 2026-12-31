import { Plus } from 'lucide-react';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { api } from '@/lib/api';
import type { AuthorizedDirectory } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { DirectoryContents } from './DirectoryContents';
import { shortenStart, splitPath } from './paths';

export function DirectoriesView() {
  const [revision, setRevision] = useState(0);
  const [selectedId, setSelectedId] = useState<string>();
  const [message, setMessage] = useState<string>();
  const directories = useLoad(`directories:${revision}`, api.directories);

  const items = directories.status === 'ready' ? directories.data : [];
  const selected = items.find(({ id }) => id === selectedId) ?? items[0];
  const error = message ?? (directories.status === 'error' ? directories.message : undefined);

  async function authorize() {
    setMessage(undefined);
    const result = await window.desktop.chooseDirectory();
    if (result.status === 'rejected') setMessage(result.message);
    if (result.status === 'authorized') {
      setSelectedId(result.directory.id);
      setRevision((current) => current + 1);
    }
  }

  async function revoke(directory: AuthorizedDirectory) {
    setMessage(undefined);
    try {
      await api.revoke(directory.id);
      setRevision((current) => current + 1);
    } catch (failure) {
      setMessage((failure as Error).message);
    }
  }

  return (
    <div className="grid min-h-0 min-w-0 grid-cols-[264px_1fr]">
      <section aria-label="Pastas autorizadas" className="flex min-h-0 flex-col border-r">
        <header className="flex h-[52px] shrink-0 items-center justify-between border-b px-4">
          <h1 className="text-lg font-semibold">Pastas</h1>
          <Button variant="primary" onClick={() => void authorize()}>
            <Plus aria-hidden size={14} strokeWidth={2} />
            Autorizar
          </Button>
        </header>
        {error && (
          <p role="alert" className="border-b px-4 py-2.5 text-sm text-destructive">
            {error}
          </p>
        )}
        <ul className="overflow-y-auto">
          {items.map((directory) => {
            const { parent, name } = splitPath(directory.path);
            const active = directory.id === selected?.id;
            return (
              <li key={directory.id}>
                <button
                  type="button"
                  aria-current={active || undefined}
                  title={directory.path}
                  onClick={() => setSelectedId(directory.id)}
                  className={cn(
                    'block w-full px-4 py-2 text-left transition-colors',
                    active ? 'bg-selected' : 'hover:bg-hover',
                  )}
                >
                  <span className="block truncate font-medium">{name}</span>
                  <span className="block truncate font-mono text-xs text-muted-foreground">
                    {shortenStart(parent, 31)}
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      </section>
      {selected ? (
        <DirectoryContents
          key={selected.id}
          directory={selected}
          onRevoke={() => void revoke(selected)}
        />
      ) : (
        <main className="p-6">
          {directories.status === 'ready' && (
            <div className="max-w-[52ch]">
              <h2 className="text-lg font-semibold">Nenhuma pasta autorizada</h2>
              <p className="mt-1 text-muted-foreground">
                O AI Workspace só lê as pastas que você autorizar. Autorize a pasta de um projeto
                para ver seu conteúdo.
              </p>
            </div>
          )}
        </main>
      )}
    </div>
  );
}
