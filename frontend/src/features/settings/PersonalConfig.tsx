import { Button } from '@/components/ui/button';
import { ConfirmAction } from '@/components/ui/confirm-action';
import { api } from '@/lib/api';
import { useLoad } from '@/lib/use-load';
import { useAllowPersonalConfig } from './use-allow-personal-config';

/** Liga e desliga a leitura de ~/.claude, que vale para todos os projetos. */
export function PersonalConfig() {
  const [config, reload] = useLoad('personal-config', api.personalConfig);
  const { allow, error } = useAllowPersonalConfig(reload);
  const { allow: allowWrite, error: writeError } = useAllowPersonalConfig(reload, true);
  if (config.status !== 'ready') return null;
  return (
    <section aria-label="Configuração pessoal" className="shrink-0 border-t px-4 py-3">
      <h2 className="font-medium">Configuração pessoal</h2>
      <p className="mt-0.5 mb-2.5 text-sm text-muted-foreground">
        {!config.data.allowed
          ? 'Não incluída. Sem ela, a análise dos projetos fica incompleta.'
          : config.data.writable
            ? 'Incluída, e o aplicativo pode alterá-la com a sua confirmação.'
            : 'Incluída na análise dos projetos, somente leitura.'}
      </p>
      {config.data.allowed ? (
        <div className="flex flex-wrap gap-2">
          {config.data.writable ? (
            <Button onClick={() => void api.revokePersonalConfig(true).then(reload)}>
              Só leitura
            </Button>
          ) : (
            <Button onClick={() => void allowWrite()}>Permitir alterar…</Button>
          )}
          <ConfirmAction
            label="Parar de ler"
            confirmLabel="Parar"
            consequence="As configurações pessoais deixam de aparecer nos projetos. Nada é apagado."
            onConfirm={async () => {
              await api.revokePersonalConfig();
              reload();
            }}
          />
        </div>
      ) : (
        <Button onClick={() => void allow()}>Incluir…</Button>
      )}
      {error}
      {writeError}
    </section>
  );
}
