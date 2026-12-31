import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { api } from '@/lib/api';
import type { Theme } from '@/lib/desktop';
import { useLoad } from '@/lib/use-load';

export function SettingsView() {
  const [status] = useLoad('status', api.systemStatus);

  return (
    <main className="overflow-y-auto">
      <header className="flex h-[52px] items-center justify-between border-b px-5">
        <h1 className="text-lg font-semibold">Ajustes</h1>
      </header>
      <ThemePicker />
      <div className="flex items-center justify-between px-5 pt-5">
        <h2 className="font-medium">Diagnóstico</h2>
        <Button onClick={() => void window.desktop.openLogs()}>Abrir logs</Button>
      </div>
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

const themes: { id: Theme; label: string }[] = [
  { id: 'system', label: 'Igual ao Windows' },
  { id: 'light', label: 'Claro' },
  { id: 'dark', label: 'Escuro' },
];

function ThemePicker() {
  const [loaded] = useLoad('theme', () => window.desktop.getTheme());
  const [chosen, setChosen] = useState<Theme>();
  const theme = chosen ?? (loaded.status === 'ready' ? loaded.data : undefined);
  return (
    <fieldset className="border-b px-5 py-4">
      <legend className="float-left mb-1.5 w-full font-medium">Tema</legend>
      <div className="clear-both flex flex-wrap gap-5">
        {themes.map(({ id, label }) => (
          <label key={id} className="flex items-center gap-2">
            <input
              type="radio"
              name="theme"
              className="size-4 accent-primary"
              checked={theme === id}
              onChange={() => {
                setChosen(id);
                void window.desktop.setTheme(id);
              }}
            />
            {label}
          </label>
        ))}
      </div>
    </fieldset>
  );
}
