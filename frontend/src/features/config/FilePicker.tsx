import { Field, Select } from '@/components/ui/field';
import type { ConfigFile } from '@/lib/api';
import type { Scope } from '@/lib/desktop';

const uses: Partial<Record<Scope, string>> = {
  LOCAL: 'só eu, neste projeto',
  PROJECT: 'todos do projeto, pelo Git',
  USER: 'só eu, em todos os projetos',
};

/** Em qual settings.json gravar, dito pelo alcance e não só pelo caminho. */
export function FilePicker({
  files,
  value,
  onChange,
  disabled = false,
}: {
  files: ConfigFile[];
  value: Scope;
  onChange: (scope: Scope) => void;
  disabled?: boolean;
}) {
  const problem = files.find(({ target }) => target.scope === value)?.problem;
  return (
    <Field label="Onde vale" hint={problem ?? undefined}>
      {(ids) => (
        <Select
          {...ids}
          disabled={disabled}
          value={value}
          onChange={(event) => onChange(event.target.value as Scope)}
        >
          {files.map(({ target, label }) => (
            <option key={target.scope} value={target.scope}>
              {uses[target.scope]} ({label})
            </option>
          ))}
        </Select>
      )}
    </Field>
  );
}

export function FileProblems({ files }: { files: ConfigFile[] }) {
  return files
    .filter(({ problem }) => problem !== null)
    .map(({ label, problem }) => (
      <p key={label} className="border-b px-5 py-2.5 text-destructive">
        <span className="font-mono text-xs break-all">{label}</span>: {problem}
      </p>
    ));
}
