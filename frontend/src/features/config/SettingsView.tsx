import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Loaded } from '@/components/ui/feedback';
import { Field, inputClass, Select } from '@/components/ui/field';
import { FocusedHeading } from '@/components/ui/focused-heading';
import { Toolbar } from '@/components/ui/toolbar';
import { scopedRow, scopeLabels, statusLabels } from '@/features/settings/labels';
import {
  api,
  type ConfigFile,
  type InventoryItem,
  type ListChange,
  type PermissionRule,
  type SettingKey,
  type Settings,
} from '@/lib/api';
import type { Scope } from '@/lib/desktop';
import { formatDateTime } from '@/lib/format';
import { useLoad } from '@/lib/use-load';
import { cn } from '@/lib/utils';
import { FilePicker, FileProblems } from './FilePicker';
import { toLines } from './lines';
import { useReview } from './use-review';

const lists: { id: PermissionRule['list']; title: string; meaning: string }[] = [
  { id: 'deny', title: 'Negar', meaning: 'Vence todas as outras, em qualquer arquivo.' },
  { id: 'ask', title: 'Perguntar', meaning: 'Vence as permitidas.' },
  { id: 'allow', title: 'Permitir', meaning: 'Roda sem perguntar.' },
];

type Mode =
  | { name: 'list' }
  | { name: 'rule' }
  | { name: 'setting'; item?: InventoryItem }
  | { name: 'versions' };

export function SettingsView({ projectId }: { projectId: string }) {
  const [settings, reload] = useLoad(`settings:${projectId}`, () => api.settings(projectId), {
    refreshOnFocus: true,
  });
  return (
    <Loaded load={settings} waiting="Lendo os ajustes…">
      {(data) => <Content data={data} onChanged={reload} />}
    </Loaded>
  );
}

function Content({ data, onChanged }: { data: Settings; onChanged: () => void }) {
  const [mode, setMode] = useState<Mode>({ name: 'list' });
  const { review, error, prepare, clear } = useReview(() => {
    setMode({ name: 'list' });
    onChanged();
  });
  const close = () => {
    clear();
    setMode({ name: 'list' });
  };
  const fileOf = (scope: Scope) => data.files.find(({ target }) => target.scope === scope);
  const wrap = (content: ReactNode) => (
    <>
      {review}
      <div className={review ? 'hidden' : 'flex min-h-0 flex-1 flex-col'}>{content}</div>
    </>
  );

  if (mode.name === 'rule') {
    return wrap(
      <RuleForm
        files={data.files}
        error={error}
        onClose={close}
        onSubmit={(file, list, text) =>
          void prepare(() => api.planListChange(file, `permissions.${list}`, { add: text }))
        }
      />,
    );
  }
  if (mode.name === 'setting') {
    return wrap(
      <SettingForm
        data={data}
        item={mode.item}
        error={error}
        onClose={close}
        onSubmit={(file, key, value) => void prepare(() => api.planSetting(file, key, value))}
        onListChange={(file, key, change) =>
          void prepare(() => api.planListChange(file, key, change))
        }
      />,
    );
  }
  if (mode.name === 'versions') {
    return wrap(
      <Versions
        files={data.files}
        error={error}
        onClose={close}
        onRestore={(file, id) => void prepare(() => api.planRestoreSettings(file.target, id))}
      />,
    );
  }

  return wrap(
    <>
      <Toolbar>
        <h3 className="mr-auto font-medium">Ajustes e permissões</h3>
        <Button onClick={() => setMode({ name: 'versions' })}>Versões</Button>
      </Toolbar>
      {error}
      <div className="@container overflow-y-auto pb-6">
        <FileProblems files={data.files} />
        <section aria-label="Permissões">
          <div className="flex items-center gap-3 px-5 pt-4">
            <h4 className="mr-auto font-medium">Permissões</h4>
            <Button onClick={() => setMode({ name: 'rule' })}>Nova regra</Button>
          </div>
          <p className="max-w-[75ch] px-5 text-sm text-muted-foreground">
            Lidas nesta ordem. Uma regra só é marcada como sem efeito quando isso é certo; o
            aplicativo não prevê se um comando seria permitido.
          </p>
          {lists.map(({ id, title, meaning }) => {
            const rules = data.permissions.filter(({ list }) => list === id);
            return (
              <section key={id} aria-label={title} className="mt-4">
                <h5 className="border-b px-5 pb-1.5">
                  <span className="font-medium">{title}</span>{' '}
                  <span className="text-sm text-muted-foreground">{meaning}</span>
                </h5>
                {rules.length === 0 && (
                  <p className="px-5 py-2 text-sm text-muted-foreground">Nenhuma regra.</p>
                )}
                <ul>
                  {rules.map((rule) => (
                    <li
                      key={`${rule.scope}:${rule.fingerprint}`}
                      className="flex items-center gap-4 border-b px-5 py-1.5"
                    >
                      <div className="min-w-0 flex-1">
                        <p className="font-mono text-xs break-all select-text">{rule.text}</p>
                        {rule.shadowedBy !== null && (
                          <p className="text-sm">Sem efeito por causa de {rule.shadowedBy}</p>
                        )}
                      </div>
                      <span className="shrink-0 text-sm text-muted-foreground">
                        {scopeLabels[rule.scope]}
                      </span>
                      <Button
                        aria-label={`Remover ${rule.text} de ${title}`}
                        onClick={() =>
                          void prepare(() =>
                            api.planListChange(fileOf(rule.scope)!, `permissions.${id}`, {
                              remove: rule.fingerprint,
                            }),
                          )
                        }
                      >
                        Remover…
                      </Button>
                    </li>
                  ))}
                </ul>
              </section>
            );
          })}
        </section>
        <section aria-label="Ajustes" className="mt-7">
          <div className="flex items-center gap-3 border-b px-5 pb-1.5">
            <h4 className="mr-auto font-medium">Ajustes</h4>
            <Button onClick={() => setMode({ name: 'setting' })}>Novo ajuste</Button>
          </div>
          {data.items.length === 0 && (
            <p className="px-5 py-2 text-sm text-muted-foreground">Nenhum ajuste definido.</p>
          )}
          <ul>
            {data.items.map((item) => {
              const editable = item.scope !== 'MANAGED' && keyOf(data.keys, item.name);
              return (
                <li key={`${item.file}:${item.name}`} className="border-b">
                  <button
                    type="button"
                    disabled={!editable}
                    onClick={() => setMode({ name: 'setting', item })}
                    className={cn(
                      scopedRow.row,
                      'w-full text-left transition-colors enabled:hover:bg-hover',
                    )}
                  >
                    <span className={scopedRow.name}>{item.name}</span>
                    <span className="text-sm text-muted-foreground">{scopeLabels[item.scope]}</span>
                    <span className="text-sm text-muted-foreground">
                      {statusLabels[item.status]}
                    </span>
                    <span className="col-span-full line-clamp-2 text-sm break-words text-muted-foreground">
                      {item.values.join(', ')}
                    </span>
                    {item.note !== null && (
                      <span className="col-span-full text-sm">{item.note}</span>
                    )}
                  </button>
                </li>
              );
            })}
          </ul>
        </section>
      </div>
    </>,
  );
}

/** `env.X` e outros mapas seguem a regra da chave de cima. */
function keyOf(keys: SettingKey[], name: string): SettingKey | undefined {
  const exact = keys.find((key) => key.name === name);
  if (exact) return exact;
  const parent = keys.find((key) => name.startsWith(`${key.name}.`));
  return parent && { ...parent, name, type: 'STRING' };
}

function RuleForm({
  files,
  error,
  onClose,
  onSubmit,
}: {
  files: ConfigFile[];
  error: ReactNode;
  onClose: () => void;
  onSubmit: (file: ConfigFile, list: PermissionRule['list'], text: string) => void;
}) {
  const [scope, setScope] = useState<Scope>('LOCAL');
  const [list, setList] = useState<PermissionRule['list']>('ask');
  const [text, setText] = useState('');
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        onSubmit(
          files.find(({ target }) => target.scope === scope)!,
          list,
          text,
        );
      }}
    >
      <Toolbar>
        <FocusedHeading>Nova regra</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
        <Button type="submit" variant="primary" disabled={text.trim() === ''}>
          Revisar alterações
        </Button>
      </Toolbar>
      {error}
      <div className="max-w-[460px] space-y-4 px-5 py-4">
        <Field label="O que fazer">
          {(ids) => (
            <Select
              {...ids}
              value={list}
              onChange={({ target }) => setList(target.value as PermissionRule['list'])}
            >
              {lists.map(({ id, title }) => (
                <option key={id} value={id}>
                  {title}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label="Regra" hint="Exemplos: Bash(git status *), Read(src/**), WebFetch">
          {(ids) => (
            <input
              {...ids}
              spellCheck={false}
              value={text}
              onChange={({ target }) => setText(target.value)}
              className={cn(inputClass, 'font-mono text-xs')}
            />
          )}
        </Field>
        <FilePicker files={files} value={scope} onChange={setScope} />
      </div>
    </form>
  );
}

function SettingForm({
  data: { files, keys },
  item,
  error,
  onClose,
  onSubmit,
  onListChange,
}: {
  data: Settings;
  item: InventoryItem | undefined;
  error: ReactNode;
  onClose: () => void;
  onSubmit: (file: ConfigFile, key: string, value: unknown) => void;
  onListChange: (file: ConfigFile, key: string, change: ListChange) => void;
}) {
  const [name, setName] = useState(item?.name ?? '');
  const [scope, setScope] = useState<Scope>(item?.scope ?? 'LOCAL');
  const key = keyOf(keys, name);
  // Só valores simples e inteiros voltam para o campo; o resto é uma descrição, não o conteúdo.
  const [text, setText] = useState(() => {
    const value = item?.values[0] ?? '';
    const simple = key !== undefined && key.type !== 'JSON' && key.type !== 'LIST';
    return simple && !value.includes('•••') ? value : '';
  });
  const [problem, setProblem] = useState<string>();
  const allowed = files.filter(({ target }) => !key || key.scopes.includes(target.scope));
  const file = allowed.find(({ target }) => target.scope === scope) ?? allowed[0];
  const isList = key?.type === 'LIST';

  function submit() {
    if (!key || !file) return;
    setProblem(undefined);
    if (isList) return onListChange(file, name, { add: toLines(text)[0] ?? '' });
    let value: unknown = text;
    if (key.type === 'BOOLEAN') value = text === 'true';
    if (key.type === 'NUMBER') value = Number(text);
    if (key.type === 'JSON') {
      try {
        value = JSON.parse(text);
      } catch {
        return setProblem('O valor não é um JSON válido.');
      }
    }
    onSubmit(file, name, value);
  }

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        submit();
      }}
    >
      <Toolbar>
        <FocusedHeading>{item ? item.name : 'Novo ajuste'}</FocusedHeading>
        <Button onClick={onClose}>Cancelar</Button>
        {item && (
          <Button variant="destructive" onClick={() => file && onSubmit(file, name, null)}>
            Remover…
          </Button>
        )}
        <Button type="submit" variant="primary" disabled={!key || !file || text.trim() === ''}>
          Revisar alterações
        </Button>
      </Toolbar>
      {error}
      <div className="max-w-[460px] space-y-4 px-5 py-4">
        {!item && (
          <Field
            label="Chave"
            hint="Da referência oficial. Para uma variável de ambiente, use env.NOME."
          >
            {(ids) => (
              <>
                <input
                  {...ids}
                  list="setting-keys"
                  spellCheck={false}
                  value={name}
                  onChange={({ target }) => {
                    setName(target.value);
                    setText('');
                  }}
                  className={cn(inputClass, 'font-mono text-xs')}
                />
                <datalist id="setting-keys">
                  {keys.map((option) => (
                    <option key={option.name} value={option.name} />
                  ))}
                </datalist>
              </>
            )}
          </Field>
        )}
        {isList && item && file && (
          <ul aria-label="Itens atuais" className="border-t">
            {item.values.map((value, index) => (
              <li key={index} className="flex items-center gap-3 border-b py-1.5">
                <span className="min-w-0 flex-1 font-mono text-xs break-all select-text">
                  {value}
                </span>
                <Button
                  aria-label={`Remover ${value}`}
                  onClick={() => onListChange(file, name, { removeAt: index })}
                >
                  Remover…
                </Button>
              </li>
            ))}
          </ul>
        )}
        {key && file && (
          <>
            <Field
              label={isList ? 'Item a acrescentar' : 'Valor'}
              {...(key.type === 'JSON' && {
                hint: item ? 'Em JSON. Substitui o valor atual inteiro.' : 'Em JSON.',
              })}
            >
              {(ids) =>
                key.type === 'BOOLEAN' || key.type === 'ENUM' ? (
                  <Select {...ids} value={text} onChange={({ target }) => setText(target.value)}>
                    <option value="">Escolha…</option>
                    {(key.type === 'ENUM' ? key.options : ['true', 'false']).map((option) => (
                      <option key={option} value={option}>
                        {option === 'true' ? 'Ligado' : option === 'false' ? 'Desligado' : option}
                      </option>
                    ))}
                  </Select>
                ) : key.type === 'JSON' ? (
                  <textarea
                    {...ids}
                    rows={8}
                    spellCheck={false}
                    value={text}
                    onChange={({ target }) => setText(target.value)}
                    className={cn(inputClass, 'h-auto py-1.5 font-mono text-xs')}
                  />
                ) : (
                  <input
                    {...ids}
                    type={key.type === 'NUMBER' ? 'number' : 'text'}
                    spellCheck={false}
                    value={text}
                    onChange={({ target }) => setText(target.value)}
                    className={inputClass}
                  />
                )
              }
            </Field>
            {problem !== undefined && (
              <p role="alert" className="text-destructive">
                {problem}
              </p>
            )}
            <FilePicker
              files={allowed}
              value={file.target.scope}
              disabled={item !== undefined}
              onChange={setScope}
            />
          </>
        )}
        {name !== '' && !key && (
          <p className="text-muted-foreground">Esta chave não está na referência oficial.</p>
        )}
      </div>
    </form>
  );
}

function Versions({
  files,
  error,
  onClose,
  onRestore,
}: {
  files: ConfigFile[];
  error: ReactNode;
  onClose: () => void;
  onRestore: (file: ConfigFile, operationId: string) => void;
}) {
  const [scope, setScope] = useState<Scope>('PROJECT');
  const file = files.find(({ target }) => target.scope === scope)!;
  const [versions] = useLoad(`settings-versions:${file.target.projectId}:${scope}`, () =>
    api.settingsVersions(file.target),
  );
  return (
    <>
      <Toolbar>
        <FocusedHeading>Versões anteriores</FocusedHeading>
        <Button onClick={onClose}>Voltar</Button>
      </Toolbar>
      {error}
      <div className="max-w-[460px] px-5 py-4">
        <FilePicker files={files} value={scope} onChange={setScope} />
      </div>
      <Loaded load={versions} waiting="Lendo as versões…">
        {(items) =>
          items.length === 0 ? (
            <p className="px-5 text-muted-foreground">
              O aplicativo ainda não alterou este arquivo.
            </p>
          ) : (
            <ul className="overflow-y-auto border-t">
              {items.map(({ operationId, title, createdAt }) => (
                <li key={operationId} className="flex items-center gap-3 border-b px-5 py-2">
                  <div className="min-w-0">
                    <p className="truncate">Antes de: {title}</p>
                    <p className="text-sm text-muted-foreground tabular-nums">
                      {formatDateTime(createdAt)}
                    </p>
                  </div>
                  <Button className="ml-auto" onClick={() => onRestore(file, operationId)}>
                    Restaurar…
                  </Button>
                </li>
              ))}
            </ul>
          )
        }
      </Loaded>
    </>
  );
}
