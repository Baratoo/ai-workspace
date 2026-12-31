import { Button } from '@/components/ui/button';
import { ConfirmAction } from '@/components/ui/confirm-action';
import type { SkillDetails } from '@/lib/api';
import { formatDateTime } from '@/lib/format';

/** De onde veio uma Skill instalada pelo aplicativo e como removê-la. */
export function SkillOrigin({
  name,
  origin,
  onRemove,
}: {
  name: string;
  origin: NonNullable<SkillDetails['origin']>;
  onRemove: () => Promise<void>;
}) {
  return (
    <section aria-label="Origem" className="mt-5 px-5">
      <h4 className="font-medium">Origem</h4>
      <p className="font-mono text-xs break-all select-text">{origin.url}</p>
      <p className="text-sm text-muted-foreground">
        Instalada em {formatDateTime(origin.installedAt)}.{' '}
        {origin.modified
          ? 'Os arquivos foram alterados depois da instalação.'
          : 'Os arquivos são iguais aos do commit.'}
      </p>
      <div className="mt-2.5 flex flex-wrap items-start gap-2">
        <Button onClick={() => void window.desktop.openGitHub(origin.url)}>Ver no GitHub</Button>
        <ConfirmAction
          label="Remover do projeto"
          confirmLabel="Remover"
          consequence={`A pasta .claude/skills/${name} sai do projeto. O aplicativo guarda uma cópia para restaurar.`}
          onConfirm={onRemove}
        />
      </div>
    </section>
  );
}
