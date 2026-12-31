import { useState, type FormEvent } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage } from '@/components/ui/feedback';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { api, type SkillPreview, type SkillSource } from '@/lib/api';
import { SkillContents } from './SkillContents';

interface Props {
  projectId: string;
  onClose: () => void;
  onInstalled: (name: string) => void;
}

/** Endereço, escolha, inspeção e só então a instalação. */
export function SkillImport({ projectId, onClose, onInstalled }: Props) {
  const [url, setUrl] = useState('');
  const [source, setSource] = useState<SkillSource>();
  const [preview, setPreview] = useState<SkillPreview>();
  const [busy, setBusy] = useState<string>();
  const [error, setError] = useState<string>();

  /** Uma etapa por vez, com espera e erro iguais em todas. */
  async function run(message: string, step: () => Promise<void>) {
    setBusy(message);
    setError(undefined);
    try {
      await step();
    } catch (failure) {
      setError((failure as Error).message);
    } finally {
      setBusy(undefined);
    }
  }

  const inspect = async (from: SkillSource, path: string) =>
    setPreview(await api.prepareSkill(projectId, from.id, path));

  function open(event: FormEvent) {
    event.preventDefault();
    void run('Consultando o GitHub…', async () => {
      setSource(undefined);
      setPreview(undefined);
      const found = await api.openSkillSource(projectId, url);
      setSource(found);
      const [only, ...others] = found.skills;
      if (only && others.length === 0) await inspect(found, only.path);
    });
  }

  function back() {
    setError(undefined);
    if (preview && source && source.skills.length > 1) setPreview(undefined);
    else if (source) {
      setSource(undefined);
      setPreview(undefined);
    } else onClose();
  }

  const title = preview?.name ?? (source && `Skills em ${source.repository}`);
  const blocked = preview?.findings.some(({ level }) => level === 'BLOCKING') ?? false;

  return (
    <>
      <div className="flex min-h-[46px] shrink-0 items-center gap-2 border-b px-5 py-2">
        {title === undefined ? (
          <h3 className="mr-auto font-medium">Importar Skill</h3>
        ) : (
          <FocusedHeading key={title}>{title}</FocusedHeading>
        )}
        <Button disabled={busy !== undefined} onClick={back}>
          Voltar
        </Button>
        {preview && source && (
          <Button
            variant="primary"
            disabled={busy !== undefined || blocked || preview.alreadyExists}
            onClick={() =>
              void run('Instalando…', async () => {
                const { name } = await api.installSkill(projectId, source.id, preview.fingerprint);
                onInstalled(name);
              })
            }
          >
            Instalar no projeto
          </Button>
        )}
      </div>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      <p role="status" className="px-5 text-muted-foreground not-empty:py-3">
        {busy}
      </p>
      <div className="overflow-y-auto pb-6">
        {preview && source ? (
          <>
            <div className="px-5 pt-1">
              {preview.description !== null && (
                <p className="max-w-[75ch] select-text">{preview.description}</p>
              )}
              <p className="mt-1 text-sm text-muted-foreground">
                {source.repository}, commit{' '}
                <span className="font-mono text-xs select-text">{source.commit.slice(0, 10)}</span>
              </p>
              {preview.alreadyExists && (
                <p className="mt-2 text-destructive">
                  O projeto já tem uma Skill chamada {preview.name}. Remova-a antes de instalar
                  esta.
                </p>
              )}
              {preview.personalWins && (
                <p className="mt-2">
                  Você tem uma Skill pessoal com este nome, e é ela que o Claude Code vai usar.
                </p>
              )}
              {blocked && (
                <p className="mt-2 text-destructive">Esta Skill não pode ser instalada por aqui.</p>
              )}
            </div>
            <SkillContents
              details={preview}
              sourceKey={`import:${source.id}:${preview.fingerprint}`}
              loadFile={(path) => api.importedFile(projectId, source.id, path)}
            />
          </>
        ) : source && source.skills.length > 1 ? (
          <ul>
            {source.skills.map(({ path, name }) => (
              <li key={path} className="border-b">
                <button
                  type="button"
                  disabled={busy !== undefined}
                  onClick={() => void run('Baixando e inspecionando…', () => inspect(source, path))}
                  className="block w-full px-5 py-2 text-left transition-colors enabled:hover:bg-hover"
                >
                  <span className="block font-medium">{name}</span>
                  <span className="block font-mono text-xs text-muted-foreground">
                    {path || '(raiz do repositório)'}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : (
          <form onSubmit={open} className="max-w-[640px] px-5 pt-1">
            <label htmlFor="skill-url" className="font-medium">
              Endereço no GitHub
            </label>
            <p className="text-sm text-muted-foreground">
              De um repositório público, de uma pasta ou de um arquivo SKILL.md. Nada é instalado
              antes de você ver os arquivos.
            </p>
            <div className="mt-2 flex gap-2">
              <input
                id="skill-url"
                type="text"
                inputMode="url"
                autoFocus
                spellCheck={false}
                placeholder="https://github.com/dono/repositorio"
                value={url}
                onChange={(event) => setUrl(event.target.value)}
                className="h-[30px] min-w-0 flex-1 rounded-md border bg-transparent px-2.5 text-sm placeholder:text-muted-foreground"
              />
              <Button
                type="submit"
                variant="primary"
                disabled={busy !== undefined || url.trim() === ''}
              >
                Inspecionar
              </Button>
            </div>
          </form>
        )}
      </div>
    </>
  );
}
