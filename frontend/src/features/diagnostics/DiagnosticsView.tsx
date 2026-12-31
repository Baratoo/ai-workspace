import { Button } from '@/components/ui/button';
import { api } from '@/lib/api';
import { useLoad } from '@/lib/use-load';

export function DiagnosticsView() {
  const [status] = useLoad('status', api.systemStatus);

  return (
    <main className="overflow-y-auto">
      <header className="flex h-[52px] items-center justify-between border-b px-5">
        <h1 className="text-lg font-semibold">Diagnóstico</h1>
        <Button onClick={() => void window.desktop.openLogs()}>Abrir logs</Button>
      </header>
      {status.status === 'error' && (
        <p role="alert" className="px-5 py-4 text-destructive">
          {status.message}
        </p>
      )}
      {status.status === 'ready' && (
        <dl className="grid grid-cols-[180px_1fr] px-5 py-3">
          <Row label="Versão do aplicativo" value={status.data.appVersion} />
          <Row label="Java" value={status.data.javaVersion} />
          <Row label="Git" value={status.data.gitVersion ?? 'Não encontrado'} />
          <Row label="SQLite" value={status.data.sqliteVersion} />
          <Row label="Esquema do banco" value={`Versão ${status.data.schemaVersion}`} />
        </dl>
      )}
    </main>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <>
      <dt className="py-1.5 text-muted-foreground">{label}</dt>
      <dd className="py-1.5 tabular-nums select-text">{value}</dd>
    </>
  );
}
