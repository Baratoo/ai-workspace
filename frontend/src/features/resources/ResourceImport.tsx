import { useState, type FormEvent } from 'react';
import { Button } from '@/components/ui/button';
import { ErrorMessage } from '@/components/ui/feedback';
import { Field, inputClass } from '@/components/ui/field';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { api, type PreparedImport, type Target } from '@/lib/api';
import type { OpenedImport, RepositoryInfo, ResourceKind, ResourceRef } from '@/lib/desktop';
import { formatDate } from '@/lib/format';
import { Contents } from './Contents';
import { kinds } from './kinds';
import { TargetPicker } from './TargetPicker';
import { WidensConsent } from './WidensConsent';

interface Props {
  kind: ResourceKind;
  /** Destino já escolhido por quem abriu; pode ser trocado antes de instalar. */
  target?: Target;
  /** Endereço de uma fonte escolhida, aberto na hora. */
  initialUrl?: string;
  onClose: () => void;
  onInstalled: (ref: ResourceRef) => void;
}

/** Origem, escolha, inspeção e só então a instalação. */
export function ResourceImport({ kind, target: given, initialUrl, onClose, onInstalled }: Props) {
  const info = kinds[kind];
  const [url, setUrl] = useState(initialUrl ?? '');
  const [source, setSource] = useState<OpenedImport>();
  const [chosen, setChosen] = useState<string>();
  const [prepared, setPrepared] = useState<PreparedImport>();
  const [target, setTarget] = useState<Target | undefined>(given);
  const [replace, setReplace] = useState(false);
  const [accepted, setAccepted] = useState(false);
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

  async function inspect(from: OpenedImport, path: string, to: Target, replacing: boolean) {
    setChosen(path);
    setAccepted(false); // o aceite vale só para o que foi inspecionado
    setPrepared(await api.prepareImport(from.id, path, to, replacing));
  }

  async function opened(found: OpenedImport) {
    setSource(found);
    setPrepared(undefined);
    const [only, ...others] = found.candidates;
    if (only && others.length === 0) {
      setChosen(only.path);
      if (target) await inspect(found, only.path, target, replace);
    }
  }

  function open(event: FormEvent) {
    event.preventDefault();
    void run('Consultando o GitHub…', async () => opened(await api.openImport(kind, url)));
  }

  function openLocal() {
    void run('Lendo os arquivos…', async () => {
      const result = await window.desktop.openLocalImport(kind);
      if (result.status === 'rejected') throw new Error(result.message);
      if (result.status === 'done') await opened(result.value);
    });
  }

  function choose(path: string) {
    if (!source) return;
    setChosen(path);
    if (target) {
      void run('Baixando e inspecionando…', () => inspect(source, path, target, replace));
    }
  }

  function retarget(next: Target | undefined, replacing: boolean) {
    setTarget(next);
    setReplace(replacing);
    setPrepared(undefined);
    if (source && chosen !== undefined && next) {
      void run('Inspecionando…', () => inspect(source, chosen, next, replacing));
    }
  }

  function back() {
    setError(undefined);
    if (chosen !== undefined && source && source.candidates.length > 1) {
      setChosen(undefined);
      setPrepared(undefined);
    } else if (source) {
      setSource(undefined);
      setChosen(undefined);
      setPrepared(undefined);
    } else onClose();
  }

  function install({ changeId, fingerprint, name }: PreparedImport) {
    if (changeId === null || fingerprint === null || !target) return;
    void run('Instalando…', async () => {
      await api.applyChange({ id: changeId, fingerprint });
      onInstalled({ kind, ...target, path: kind === 'SKILL' ? name : `${name}.md` });
    });
  }

  const candidate = source?.candidates.find(({ path }) => path === chosen);
  const title =
    prepared?.name ??
    candidate?.name ??
    (source && `${info.plural} em ${source.repository ?? 'pasta local'}`);

  return (
    <>
      <Toolbar>
        <FocusedHeading key={title}>{title ?? `Importar ${info.singular}`}</FocusedHeading>
        <Button disabled={busy !== undefined} onClick={back}>
          Voltar
        </Button>
        {candidate && (
          <Button
            variant="primary"
            disabled={
              busy !== undefined ||
              !prepared ||
              prepared.changeId === null ||
              (prepared.widens && !accepted)
            }
            onClick={() => prepared && install(prepared)}
          >
            Instalar
          </Button>
        )}
      </Toolbar>
      {error !== undefined && <ErrorMessage className="border-b px-5 py-2.5">{error}</ErrorMessage>}
      <p role="status" className="px-5 text-muted-foreground not-empty:py-3">
        {busy}
      </p>
      <div className="overflow-y-auto pb-6">
        {source && candidate ? (
          <>
            <div className="max-w-[640px] px-5 pt-1">
              {prepared?.description != null && (
                <p className="max-w-[75ch] select-text">{prepared.description}</p>
              )}
              {source.repository !== null && (
                <p className="mt-1 text-sm text-muted-foreground">
                  {source.repository}, commit{' '}
                  <span className="font-mono text-xs select-text">
                    {source.commit?.slice(0, 10)}
                  </span>
                </p>
              )}
              <div className="mt-3 max-w-[380px]">
                <TargetPicker
                  label="Instalar em"
                  value={target}
                  onChange={(next) => retarget(next, replace)}
                />
              </div>
              {prepared?.exists && (
                <label className="mt-3 flex items-start gap-2.5">
                  <input
                    type="checkbox"
                    className="mt-0.5 size-4 accent-primary"
                    checked={replace}
                    onChange={(event) => retarget(target, event.target.checked)}
                  />
                  Já existe {prepared.name} no destino. Substituir; a versão atual fica guardada.
                </label>
              )}
              {prepared?.warnings.map((warning) => (
                <p key={warning} className="mt-2">
                  {warning}
                </p>
              ))}
              {prepared?.widens && (
                <WidensConsent className="mt-3" accepted={accepted} onChange={setAccepted} />
              )}
              {prepared?.reason != null && (
                <p className="mt-2 text-destructive">{prepared.reason}</p>
              )}
              {prepared?.blocked && (
                <p className="mt-2 text-destructive">Não pode ser instalado por aqui.</p>
              )}
            </div>
            {prepared && (
              <Contents
                files={prepared.files}
                findings={prepared.findings}
                sourceKey={`import:${source.id}:${chosen}`}
                loadFile={(path) => api.importedFile(source.id, path)}
              />
            )}
          </>
        ) : source ? (
          <>
            {source.details && <RepositoryFacts info={source.details} />}
            <ul className="border-t">
              {source.candidates.map(({ path, name }) => (
                <li key={path} className="border-b">
                  <button
                    type="button"
                    disabled={busy !== undefined}
                    onClick={() => choose(path)}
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
          </>
        ) : (
          <form onSubmit={open} className="max-w-[640px] px-5 pt-1">
            <Field
              label="Endereço no GitHub"
              hint={`De um repositório público, de uma pasta ou de um arquivo ${kind === 'SKILL' ? 'SKILL.md' : '.md'}. Nada é instalado antes de você ver os arquivos.`}
            >
              {(ids) => (
                <div className="flex gap-2">
                  <input
                    {...ids}
                    type="text"
                    inputMode="url"
                    autoFocus
                    spellCheck={false}
                    placeholder="https://github.com/dono/repositorio"
                    value={url}
                    onChange={(event) => setUrl(event.target.value)}
                    className={inputClass}
                  />
                  <Button
                    type="submit"
                    variant="primary"
                    disabled={busy !== undefined || url.trim() === ''}
                  >
                    Inspecionar
                  </Button>
                </div>
              )}
            </Field>
            <Button className="mt-4" disabled={busy !== undefined} onClick={openLocal}>
              {kind === 'SKILL' ? 'Escolher pasta deste computador…' : 'Escolher arquivo…'}
            </Button>
          </form>
        )}
      </div>
    </>
  );
}

export function RepositoryFacts({ info }: { info: RepositoryInfo }) {
  return (
    <div className="px-5 pt-1 pb-3">
      {info.description !== null && <p className="max-w-[75ch]">{info.description}</p>}
      <p className="text-sm text-muted-foreground">
        {[
          info.license === null ? 'licença não identificada' : `licença ${info.license}`,
          `${info.stars.toLocaleString('pt-BR')} estrelas`,
          info.pushedAt !== null && `última mudança em ${formatDate(info.pushedAt)}`,
          info.archived && 'arquivado pelo dono',
        ]
          .filter(Boolean)
          .join(', ')}
      </p>
    </div>
  );
}
