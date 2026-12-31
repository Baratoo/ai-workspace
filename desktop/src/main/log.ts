import { appendFileSync, mkdirSync, renameSync, statSync } from 'node:fs';
import { join } from 'node:path';

const MAX_BYTES = 2 * 1024 * 1024;

export type Log = (message: string) => void;

/** Log simples em arquivo. Nunca registre token, corpo de requisição ou conteúdo de arquivos. */
export function createLog(directory: string): Log {
  mkdirSync(directory, { recursive: true });
  const file = join(directory, 'desktop.log');
  try {
    if (statSync(file).size > MAX_BYTES) renameSync(file, `${file}.1`);
  } catch {
    // Primeira execução: o arquivo ainda não existe.
  }
  return (message) => {
    try {
      appendFileSync(file, `${new Date().toISOString()} ${message}\n`);
    } catch {
      // Falha de log não pode derrubar o aplicativo.
    }
  };
}
