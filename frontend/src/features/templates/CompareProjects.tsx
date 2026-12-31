import { useState } from 'react';
import { Loaded } from '@/components/ui/feedback';
import { Field, Select } from '@/components/ui/field';
import { useReview } from '@/features/config/use-review';
import { api } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { ProjectSelect } from './ProjectSelect';
import { TransferItems } from './TransferItems';

/** Diferenças do ambiente entre dois projetos, e o que levar de um para o outro. */
export function CompareProjects({ projectId }: { projectId: string }) {
  const [other, setOther] = useState<string>();
  const [bring, setBring] = useState(true);
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="grid gap-3 border-b px-5 py-3 @lg:grid-cols-2">
        <ProjectSelect label="Comparar com" value={other} exclude={projectId} onChange={setOther} />
        <Field label="Sentido">
          {(ids) => (
            <Select
              {...ids}
              value={bring ? 'bring' : 'take'}
              onChange={({ target }) => setBring(target.value === 'bring')}
            >
              <option value="bring">Trazer para este projeto</option>
              <option value="take">Levar para o outro projeto</option>
            </Select>
          )}
        </Field>
      </div>
      {other === undefined ? (
        <p className="max-w-[60ch] px-5 py-4 text-muted-foreground">
          Escolha outro projeto para ver o que há de diferente nas instruções, rules, Skills,
          subagents, hooks, permissões, ajustes e servidores MCP. Arquivos locais e pessoais não
          entram.
        </p>
      ) : (
        <Comparison
          key={`${other}:${bring}`}
          from={bring ? other : projectId}
          to={bring ? projectId : other}
        />
      )}
    </div>
  );
}

function Comparison({ from, to }: { from: string; to: string }) {
  const [revision, setRevision] = useState(0);
  const [items] = useLoad(`compare:${from}:${to}:${revision}`, () => api.compareProjects(from, to));
  const { review, error, prepare } = useReview(() => setRevision((current) => current + 1));
  return (
    <>
      {review}
      {/* Fica montado durante a revisão, para "Cancelar" devolver a mesma seleção. */}
      <div hidden={Boolean(review)} className="contents">
        {error}
        <Loaded load={items} waiting="Comparando…">
          {(data) => (
            <TransferItems
              key={revision}
              items={data}
              onReview={(selection) => prepare(() => api.planCopyItems(from, to, selection))}
            />
          )}
        </Loaded>
      </div>
    </>
  );
}
