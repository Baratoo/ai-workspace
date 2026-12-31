import { readFileSync, writeFileSync } from 'node:fs';
import { themes, type Theme } from '../shared/bridge';

/** Preferências que valem antes de o serviço local abrir. Conteúdo inválido volta ao padrão. */
export class Preferences {
  private current: Theme;
  private client: string | null = null;

  constructor(private readonly path: string) {
    this.current = 'system';
    try {
      const { theme, githubClientId } = JSON.parse(readFileSync(path, 'utf8')) as {
        theme?: unknown;
        githubClientId?: unknown;
      };
      if (typeof githubClientId === 'string') this.client = githubClientId;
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
    this.save();
    return this.current;
  }

  /** Identificador público do GitHub App do usuário. */
  get githubClientId(): string | null {
    return this.client;
  }

  setGithubClientId(value: string): void {
    this.client = value;
    this.save();
  }

  private save(): void {
    writeFileSync(
      this.path,
      JSON.stringify({ theme: this.current, githubClientId: this.client ?? undefined }),
    );
  }
}
