/** Uma entrada por linha. */
export const toLines = (text: string): string[] =>
  text
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean);

/** `NOME=valor` por linha. O valor pode ter outros sinais de igual. */
export function toPairs(text: string): Record<string, string> {
  return Object.fromEntries(
    toLines(text).map((line) => {
      const at = line.indexOf('=');
      return at < 0 ? [line, ''] : [line.slice(0, at).trim(), line.slice(at + 1).trim()];
    }),
  );
}

export const fromPairs = (pairs: unknown): string =>
  Object.entries((pairs ?? {}) as Record<string, string>)
    .map(([name, value]) => `${name}=${value}`)
    .join('\n');

/** Só faz sentido ao editar: em algo novo não há valor guardado. */
export const KEEPS_HIDDEN = '••• mantém o valor atual, se o destino for o mesmo.';
