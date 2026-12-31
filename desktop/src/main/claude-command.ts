import { execFile } from 'node:child_process';
import { existsSync, readdirSync } from 'node:fs';
import { delimiter, extname, isAbsolute, join } from 'node:path';

type Environment = Record<string, string | undefined>;

const pathFolders = (environment: Environment): string[] =>
  (environment['PATH'] ?? environment['Path'] ?? '')
    .split(delimiter)
    .map((entry) => entry.replaceAll('"', ''))
    // Entradas relativas apontariam para a pasta em que o aplicativo foi aberto.
    .filter((entry) => isAbsolute(entry) && !/^[\\/]{2}/.test(entry));

/**
 * Claude Code instalado. Só o executável: a versão em `.cmd` exigiria um shell, que interpretaria os
 * argumentos.
 */
export function findClaude(environment: Environment, home: string): string | undefined {
  const name = process.platform === 'win32' ? 'claude.exe' : 'claude';
  return [
    ...pathFolders(environment).map((folder) => join(folder, name)),
    join(home, '.local/bin', name),
    ...extensionBinaries(join(home, '.vscode/extensions'), name),
  ].find(existsSync);
}

/** A extensão do VS Code traz o mesmo programa; a mais nova primeiro. */
function extensionBinaries(folder: string, name: string): string[] {
  try {
    return readdirSync(folder)
      .filter((entry) => entry.startsWith('anthropic.claude-code-'))
      .sort((a, b) => b.localeCompare(a, 'en', { numeric: true }))
      .map((entry) => join(folder, entry, 'resources/native-binary', name));
  } catch {
    return [];
  }
}

export interface CommandResult {
  ok: boolean;
  output: string;
}

/** Sem shell, com tempo máximo. */
export function run(
  executable: string,
  args: string[],
  cwd: string,
  timeout = 60_000,
): Promise<CommandResult> {
  return new Promise((resolve) => {
    execFile(
      executable,
      args,
      { cwd, timeout, windowsHide: true, maxBuffer: 1024 * 1024, encoding: 'utf8' },
      (error, stdout, stderr) => resolve({ ok: error === null, output: `${stdout}\n${stderr}` }),
    ).stdin?.end();
  });
}

/** Só a situação: o resto da saída repete variáveis e cabeçalhos, que podem ter credenciais. */
export function statusLines(output: string): string | undefined {
  const lines = output
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => /^(status|issue):/i.test(line));
  return lines.length > 0 ? lines.join('\n').slice(0, 500) : undefined;
}

/** Um pedido de início de conversa MCP, sem credenciais. Redirecionamentos não são seguidos. */
export async function checkHttp(url: string, timeout = 10_000): Promise<string> {
  try {
    const response = await fetch(url, {
      method: 'POST',
      redirect: 'manual',
      credentials: 'omit',
      signal: AbortSignal.timeout(timeout),
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json, text/event-stream',
      },
      body: JSON.stringify({
        jsonrpc: '2.0',
        id: 1,
        method: 'initialize',
        params: {
          protocolVersion: '2025-06-18',
          capabilities: {},
          clientInfo: { name: 'ai-workspace', version: '1' },
        },
      }),
    });
    await response.body?.cancel();
    if (response.ok) return 'O servidor respondeu.';
    if (response.status === 401 || response.status === 403) {
      return `O servidor respondeu e pede autenticação (${response.status}).`;
    }
    return `O endereço respondeu com o código ${response.status}.`;
  } catch {
    return 'O servidor não respondeu.';
  }
}

/** Nomes que faltam no ambiente em que o aplicativo abriu. Valores nunca saem daqui. */
export function missingFrom(
  environment: Environment,
  variables: string[],
  commands: string[],
): { variables: string[]; commands: string[] } {
  const known = new Set(
    Object.entries(environment)
      .filter(([, value]) => value !== undefined)
      .map(([name]) => name.toUpperCase()),
  );
  const extensions = ['', ...(environment['PATHEXT'] ?? '.EXE;.CMD;.BAT').split(';')];
  const exists = (path: string) =>
    (extname(path) ? [''] : extensions).some((extension) => existsSync(path + extension));
  return {
    variables: variables.filter((name) => !known.has(name.toUpperCase())),
    commands: commands.filter(
      (command) =>
        // Só olhar um caminho de rede já faria o Windows enviar credenciais ao outro computador.
        !/^\s*[\\/]{2}/.test(command) &&
        // Caminho relativo ou com variável depende de onde o Claude Code abre: não dá para afirmar.
        !/\$\{/.test(command) &&
        (isAbsolute(command)
          ? !exists(command)
          : !/[\\/]/.test(command) &&
            !pathFolders(environment).some((folder) => exists(join(folder, command)))),
    ),
  };
}

const POLICY = 'SOFTWARE\\Policies\\ClaudeCode';

/** Política da organização no registro do Windows; nulo quando não existe. */
export async function registryPolicy(
  environment: Environment,
): Promise<{ machine: string | null; user: string | null }> {
  const windows = environment['SystemRoot'];
  if (process.platform !== 'win32' || !windows) return { machine: null, user: null };
  const read = async (root: string) => {
    const { ok, output } = await run(
      join(windows, 'System32/reg.exe'),
      ['query', `${root}\\${POLICY}`, '/v', 'Settings'],
      windows,
      5_000,
    );
    return ok ? registryValue(output) : null;
  };
  const [machine, user] = await Promise.all([read('HKLM'), read('HKCU')]);
  return { machine, user };
}

export function registryValue(output: string): string | null {
  return /^\s+Settings\s+REG_(?:EXPAND_)?SZ\s+([\s\S]*\S)\s*$/m.exec(output)?.[1] ?? null;
}
