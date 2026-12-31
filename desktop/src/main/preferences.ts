import { readFileSync, writeFileSync } from 'node:fs';
import { themes, type Theme } from '../shared/bridge';

/** Preferências que valem antes de o serviço local abrir. Conteúdo inválido volta ao padrão. */
export class Preferences {
  private current: Theme;

  constructor(private readonly path: string) {
    this.current = 'system';
    try {
      const { theme } = JSON.parse(readFileSync(path, 'utf8')) as { theme?: unknown };
      this.current = themes.find((name) => name === theme) ?? 'system';
    } catch {
      // Primeira abertura.
    }
  }

  get theme(): Theme {
    return this.current;
  }

  setTheme(value: unknown): Theme {
    this.current = themes.find((name) => name === value) ?? this.current;
    writeFileSync(this.path, JSON.stringify({ theme: this.current }));
    return this.current;
  }
}
