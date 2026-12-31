import { spawnSync } from 'node:child_process';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

export const root = fileURLToPath(new URL('..', import.meta.url));
export const jdk = join(root, '.tools/jdk-25');
export const isWindows = process.platform === 'win32';
export const exe = (name) => (isWindows ? `${name}.exe` : name);

/** Executa um programa sem shell e interrompe o script se ele falhar. */
export function run(command, args, options = {}) {
  const result = spawnSync(command, args, { stdio: 'inherit', cwd: root, ...options });
  if (result.error) throw result.error;
  if (result.status !== 0) process.exit(result.status ?? 1);
  return result;
}

/** Executa um script JavaScript de um pacote com o Node atual, sem depender de .cmd. */
export const runNode = (script, args, options) => run(process.execPath, [script, ...args], options);
