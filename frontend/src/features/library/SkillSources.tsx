import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage, Loaded } from '@/components/ui/feedback';
import { inputClass } from '@/components/ui/field';
import { Toolbar } from '@/components/ui/toolbar';
import { RepositoryFacts } from '@/features/resources/ResourceImport';
import { useGitHub } from '@/features/github/use-github';
import { api } from '@/lib/api';
import type { RepositoryInfo } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';

const urlOf = (repository: string) => `https://github.com/${repository}`;

function SearchForm({
  label,
  placeholder,
  disabled,
  onSearch,
}: {
  label: string;
  placeholder: string;
  disabled: boolean;
  onSearch: (query: string) => void;
}) {
  return (
    <form
      role="search"
      className="mt-1.5 flex max-w-[520px] gap-2 px-5"
      onSubmit={(event) => {
        event.preventDefault();
        const query = String(new FormData(event.currentTarget).get('query')).trim();
        if (query) onSearch(query);
      }}
    >
      <input
        name="query"
        type="search"
        aria-label={label}
        placeholder={placeholder}
        className={inputClass}
      />
      <Button type="submit" variant="primary" disabled={disabled}>
        Procurar
      </Button>
    </form>
  );
}

/** Pesquisa dentro dos arquivos SKILL.md. O GitHub só a oferece a quem tem conta conectada. */
function SkillFileSearch({ onOpen }: { onOpen: (url: string) => void }) {
  const [query, setQuery] = useState('');
  const [results] = useLoad(`skill-files:${query}`, () =>
    query === '' ? Promise.resolve([]) : api.searchSkillFiles(query),
  );
  return (
    <section aria-label="Pesquisa em Skills" className="border-t py-4">
      <h3 className="px-5 font-medium">Procurar dentro das Skills</h3>
      <SearchForm
        label="Texto da Skill"
        placeholder="Palavras do SKILL.md"
        disabled={query !== '' && results.status === 'loading'}
        onSearch={setQuery}
      />
      {query !== '' && (
        <Loaded load={results} waiting="Consultando o GitHub…">
          {(items) =>
            items.length === 0 ? (
              <p role="status" className="px-5 pt-3 text-muted-foreground">
                Nada encontrado.
              </p>
            ) : (
              <ul className="mt-3 border-t">
                {items.map(({ repository, path, url }) => (
                  <li key={url} className="flex items-center gap-2 border-b px-5 py-1.5">
                    <span className="mr-auto min-w-0">
                      <span className="block truncate font-medium">
                        {path.split('/').at(-1) || repository}
                      </span>
                      <span className="block truncate text-sm text-muted-foreground">
                        {repository}
                        {path && `, ${path}`}
                      </span>
                    </span>
                    <Button
                      aria-label={`Inspecionar ${path || repository}`}
                      onClick={() => onOpen(url)}
                    >
                      Inspecionar
                    </Button>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      )}
    </section>
  );
}

/** Repositórios guardados pelo usuário e a pesquisa por novos. */
export function SkillSources({ onOpen }: { onOpen: (url: string) => void }) {
  const [sources, reload] = useLoad('skill-sources', api.skillSources);
  const account = useGitHub();
  const [results, setResults] = useState<RepositoryInfo[]>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const saved = sources.status === 'ready' ? sources.data : [];

  async function run(step: () => Promise<void>) {
    setBusy(true);
    setError(undefined);
    try {
      await step();
    } catch (failure) {
      setError((failure as Error).message);
    } finally {
      setBusy(false);
    }
  }

  const keep = (url: string) =>
    void run(async () => {
      await api.addSkillSource(url);
      reload();
    });

  return (
    <>
      <Toolbar>
        <h2 className="mr-auto text-lg font-semibold">Fontes de Skills</h2>
      </Toolbar>
      <div className="overflow-y-auto pb-6">
        <section aria-label="Repositórios guardados" className="py-4">
          <h3 className="px-5 font-medium">Repositórios guardados</h3>
          <Loaded load={sources} waiting="Lendo as fontes…">
            {(items) =>
              items.length === 0 ? (
                <p className="px-5 text-muted-foreground">
                  Guarde aqui os repositórios em que você confia, para voltar a eles depois.
                </p>
              ) : (
                <ul className="mt-1.5 border-t">
                  {items.map((repository) => (
                    <li key={repository} className="flex items-center gap-2 border-b px-5 py-1.5">
                      <span className="mr-auto min-w-0 truncate">{repository}</span>
                      <Button onClick={() => onOpen(urlOf(repository))}>Abrir</Button>
                      <Button
                        aria-label={`Esquecer ${repository}`}
                        disabled={busy}
                        onClick={() =>
                          void run(async () => {
                            await api.removeSkillSource(repository);
                            reload();
                          })
                        }
                      >
                        Esquecer
                      </Button>
                    </li>
                  ))}
                </ul>
              )
            }
          </Loaded>
        </section>
        <section aria-label="Pesquisa" className="border-t py-4">
          <h3 className="px-5 font-medium">Procurar repositórios</h3>
          <SearchForm
            label="Assunto da Skill"
            placeholder="Assunto: testes, delphi, sql…"
            disabled={busy}
            onSearch={(query) =>
              void run(async () => setResults(await api.searchSkillSources(query)))
            }
          />
          {error !== undefined && <ErrorMessage className="px-5 pt-3">{error}</ErrorMessage>}
          <p role="status" className="px-5 text-muted-foreground not-empty:pt-3">
            {busy ? 'Consultando o GitHub…' : results?.length === 0 ? 'Nada encontrado.' : ''}
          </p>
          <ul className="mt-3 border-t empty:border-0">
            {results?.map((repository) => (
              <li key={repository.fullName} className="border-b pt-2.5">
                <div className="flex items-center gap-2 px-5 pb-1">
                  <span className="mr-auto min-w-0 truncate font-medium">
                    {repository.fullName}
                  </span>
                  {!saved.includes(repository.fullName) && (
                    <Button disabled={busy} onClick={() => keep(repository.url)}>
                      Guardar
                    </Button>
                  )}
                  <Button onClick={() => onOpen(repository.url)}>Ver Skills</Button>
                </div>
                <RepositoryFacts info={repository} />
              </li>
            ))}
          </ul>
          <p className="max-w-[75ch] px-5 pt-3 text-sm text-muted-foreground">
            {account?.status === 'disconnected' &&
              'Com uma conta conectada em GitHub, também dá para procurar dentro das Skills. '}
            Estrelas e descrição não dizem se uma Skill é segura. Toda importação passa pela
            inspeção.
          </p>
        </section>
        {account?.status === 'connected' && <SkillFileSearch onOpen={onOpen} />}
      </div>
    </>
  );
}
