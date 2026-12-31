import { spawn } from 'node:child_process';
import { existsSync, readdirSync } from 'node:fs';
import { delimiter, isAbsolute, join } from 'node:path';
import type { Program } from '../shared/bridge';

type Environment = Record<string, string | undefined>;

/** Executáveis por caminho absoluto: nada é procurado no PATH nem na pasta do projeto. */
export function findPrograms(environment: Environment): Partial<Record<Program, string>> {
  const { SystemRoot: windows, LOCALAPPDATA: local, ProgramFiles: programFiles } = environment;
  const vscode = [local && join(local, 'Programs'), programFiles]
    .flatMap((base) => (base ? [join(base, 'Microsoft VS Code/Code.exe')] : []))
    .find(existsSync);
  const intellij = [
    programFiles && join(programFiles, 'JetBrains'),
    local && join(local, 'Programs'),
  ]
    .flatMap((base) => (base ? intellijIn(base) : []))
    .at(-1);
  const explorer = windows && join(windows, 'explorer.exe');
  const terminal = windows && join(windows, 'System32/WindowsPowerShell/v1.0/powershell.exe');
  return {
    ...(explorer && existsSync(explorer) && { explorer }),
    ...(terminal && existsSync(terminal) && { terminal }),
    ...(vscode && { vscode }),
    ...(intellij && { intellij }),
  };
}

/**
 * Git instalado, por caminho absoluto. Entradas relativas do PATH são ignoradas: apontariam para a
 * pasta em que o aplicativo foi aberto.
 */
export function findGit(environment: Environment): string | undefined {
  const name = process.platform === 'win32' ? 'git.exe' : 'git';
  const { ProgramFiles: programFiles } = environment;
  const path = environment['PATH'] ?? environment['Path'] ?? '';
  return [
    ...path
      .split(delimiter)
      .map((entry) => entry.replaceAll('"', ''))
      .filter((entry) => isAbsolute(entry) && !/^[\\/]{2}/.test(entry)),
    ...(programFiles ? [join(programFiles, 'Git/cmd')] : []),
  ]
    .map((entry) => join(entry, name))
    .find(existsSync);
}

function intellijIn(base: string): string[] {
  try {
    return readdirSync(base)
      .filter((name) => name.startsWith('IntelliJ IDEA'))
      .sort((a, b) => a.localeCompare(b, 'en', { numeric: true }))
      .map((name) => join(base, name, 'bin/idea64.exe'))
      .filter(existsSync);
  } catch {
    return [];
  }
}

/** Abre sem shell. O caminho vai como argumento único ou como pasta de trabalho. */
export async function openWith(
  program: Exclude<Program, 'explorer'>,
  executable: string,
  directory: string,
  environment: Environment,
): Promise<void> {
  if (program === 'terminal') {
    // Só o cmd sabe criar uma janela de console; os argumentos são fixos e o caminho não entra neles.
    const start = `/d /c start "" "${executable}" -NoExit`;
    return launch(join(environment['SystemRoot'] ?? '', 'System32/cmd.exe'), [start], {
      cwd: directory,
      windowsVerbatimArguments: true,
      windowsHide: true,
    });
  }
  return launch(executable, [directory], {});
}

function launch(executable: string, args: string[], options: object): Promise<void> {
  return new Promise((resolve, reject) => {
    const child = spawn(executable, args, { ...options, stdio: 'ignore', detached: false });
    child.once('error', reject);
    child.once('spawn', () => {
      child.unref();
      resolve();
    });
  });
}
