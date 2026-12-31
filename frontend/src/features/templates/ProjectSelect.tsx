import { Field, Select } from '@/components/ui/field';
import { api } from '@/lib/api';
import { useLoad } from '@/lib/use-load';

export function ProjectSelect({
  label,
  empty = 'Escolha…',
  value,
  exclude,
  onChange,
}: {
  label: string;
  /** Texto de quando não há projeto escolhido. */
  empty?: string;
  value: string | undefined;
  exclude?: string;
  onChange: (projectId: string | undefined) => void;
}) {
  const [projects] = useLoad('projects-available', api.projects);
  const options = projects.status === 'ready' ? projects.data : [];
  return (
    <Field label={label}>
      {(ids) => (
        <Select
          {...ids}
          value={value ?? ''}
          onChange={({ target }) => onChange(target.value || undefined)}
        >
          <option value="">{empty}</option>
          {options
            .filter(({ id, available }) => available && id !== exclude)
            .map(({ id, name }) => (
              <option key={id} value={id}>
                {name}
              </option>
            ))}
        </Select>
      )}
    </Field>
  );
}
