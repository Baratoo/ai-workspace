import { Field, Select } from '@/components/ui/field';
import { api, type Target } from '@/lib/api';
import { useLoad } from '@/lib/use-load';

const PERSONAL = 'personal';

const loadTargets = async () => {
  const [projects, personal] = await Promise.all([api.projects(), api.personalConfig()]);
  return { projects: projects.filter(({ available }) => available), personal };
};

/** Projeto ou escopo pessoal onde gravar. O pessoal só aparece com permissão de gravação. */
export function TargetPicker({
  label,
  value,
  exclude,
  onChange,
}: {
  label: string;
  value: Target | undefined;
  /** Origem de uma cópia, que não pode ser também o destino. */
  exclude?: Target;
  onChange: (target: Target | undefined) => void;
}) {
  const [targets] = useLoad('targets', loadTargets);
  const { projects, personal } =
    targets.status === 'ready' ? targets.data : { projects: [], personal: undefined };
  const personalExcluded = exclude?.scope === 'USER';
  return (
    <Field
      label={label}
      hint={
        personal && !personal.writable && !personalExcluded
          ? 'Para usar em todos os projetos, permita alterar a configuração pessoal em Pastas.'
          : undefined
      }
    >
      {(ids) => (
        <Select
          {...ids}
          value={value === undefined ? '' : value.scope === 'USER' ? PERSONAL : value.projectId!}
          onChange={({ target: { value: chosen } }) =>
            onChange(
              chosen === ''
                ? undefined
                : chosen === PERSONAL
                  ? { scope: 'USER', projectId: null }
                  : { scope: 'PROJECT', projectId: chosen },
            )
          }
        >
          <option value="">Escolha…</option>
          {personal?.writable && !personalExcluded && (
            <option value={PERSONAL}>Pessoal, em todos os projetos</option>
          )}
          {projects
            .filter(({ id }) => id !== exclude?.projectId)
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
