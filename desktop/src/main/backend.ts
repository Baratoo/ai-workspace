import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { createInterface } from 'node:readline';
import type { BackendState } from '../shared/bridge';
import type { ClaudePaths } from './claude-paths';
import type { Log } from './log';

const READY = /^AIW_READY (\d{1,5})$/;
const FAILURE_MESSAGE = 'O serviço local não iniciou. Consulte os logs para ver a causa.';
const CRASH_MESSAGE = 'O serviço local parou de funcionar. Tente reiniciá-lo.';

/** Só o necessário: variáveis como JAVA_TOOL_OPTIONS ou SPRING_* alterariam o backend. */
const INHERITED_ENV = ['SystemRoot', 'TEMP', 'TMP', 'USERPROFILE', 'HOME', 'LANG'];

export interface BackendOptions {
  javaPath: string;
  jarPath: string;
  dataDirectory: string;
  /** Configurações que o backend lê; ver `claude-paths.ts`. */
  claude: ClaudePaths;
  workingDirectory: string;
  /** Chave, em base64, que cifra as versões guardadas pelo backend. */
  dataKey: () => string;
  /** Caminho absoluto do Git, se instalado. */
  gitPath: string | undefined;
  /** Troca o endereço do GitHub; nunca definido no aplicativo instalado. */
  githubUrl?: string | undefined;
  log: Log;
  onState: (state: BackendState) => void;
  /** Entregas ao backend que a interface precisa encontrar prontas. */
  beforeReady?: () => Promise<unknown>;
  startTimeoutMs?: number;
  stopTimeoutMs?: number;
}

interface Connection {
  origin: string;
  token: string;
}

/** Dono do processo Java: inicia, descobre a porta, autentica as chamadas e encerra. */
export class Backend {
  private process: ChildProcessWithoutNullStreams | undefined;
  private connection: Connection | undefined;
  private current: BackendState = { status: 'starting' };

  constructor(private readonly options: BackendOptions) {}

  get state(): BackendState {
    return this.current;
  }

  start(): void {
    if (this.process) return;
    const { javaPath, jarPath, dataDirectory, claude, workingDirectory, gitPath, githubUrl, log } =
      this.options;
    this.setState({ status: 'starting' });

    const token = randomBytes(32).toString('base64url');
    const child = spawn(
      javaPath,
      [
        '-Xmx256m',
        '-XX:+UseSerialGC',
        '-XX:TieredStopAtLevel=1',
        '-Djava.net.useSystemProxies=true',
        '-jar',
        jarPath,
        '--spring.config.location=classpath:/',
        ...Object.entries({
          'data-dir': dataDirectory,
          'claude-home': claude.home,
          'claude-json': claude.userConfig,
          'managed-dir': claude.managed,
          'git-path': gitPath ?? '',
        }).map(([name, path]) => `--app.${name}=${path.replaceAll('\\', '/')}`),
        ...(githubUrl ? [`--app.github-api=${githubUrl}`, `--app.github-raw=${githubUrl}`] : []),
      ],
      {
        cwd: workingDirectory,
        env: Object.fromEntries(INHERITED_ENV.map((name) => [name, process.env[name]])),
        windowsHide: true,
      },
    );
    this.process = child;
    log(`backend: iniciando (pid ${child.pid ?? 'nenhum'})`);

    const timeout = setTimeout(() => {
      log('backend: tempo limite de inicialização');
      child.kill();
    }, this.options.startTimeoutMs ?? 60_000);

    // Se o processo morrer antes de ler os segredos, a escrita falha; 'exit' trata o caso.
    child.stdin.on('error', () => undefined);
    child.stdin.write(`${token}\n${this.options.dataKey()}\n`);

    createInterface({ input: child.stdout }).on('line', (line) => {
      const port = Number(READY.exec(line)?.[1]);
      if (!port || this.process !== child) return;
      clearTimeout(timeout);
      this.connection = { origin: `http://127.0.0.1:${port}`, token };
      const announce = () => {
        if (this.process !== child) return;
        log('backend: pronto');
        this.setState({ status: 'ready' });
      };
      const { beforeReady = () => Promise.resolve() } = this.options;
      beforeReady()
        .catch((error: Error) => log(`backend: ${error.message}`))
        .finally(announce);
    });
    createInterface({ input: child.stderr }).on('line', (line) => log(`backend stderr: ${line}`));

    let finished = false;
    const finish = (reason: string) => {
      if (finished) return;
      finished = true;
      clearTimeout(timeout);
      log(`backend: ${reason}`);
      if (this.process !== child) return; // encerramento pedido por stop()
      const wasReady = this.connection !== undefined;
      this.process = undefined;
      this.connection = undefined;
      this.setState({ status: 'failed', message: wasReady ? CRASH_MESSAGE : FAILURE_MESSAGE });
    };
    child.once('error', (error) => finish(`falha ao executar: ${error.message}`));
    child.once('exit', (code) => finish(`encerrado (código ${code ?? 'sinal'})`));
  }

  /** Fecha o stdin, que é o pedido de encerramento limpo, e força após o tempo limite. */
  async stop(): Promise<void> {
    const child = this.process;
    this.process = undefined;
    this.connection = undefined;
    if (!child || child.exitCode !== null || child.pid === undefined) return;
    await new Promise<void>((resolve) => {
      const force = setTimeout(() => {
        this.options.log('backend: encerramento forçado');
        child.kill();
      }, this.options.stopTimeoutMs ?? 5_000);
      child.once('exit', () => {
        clearTimeout(force);
        resolve();
      });
      child.stdin.end();
    });
  }

  async restart(): Promise<void> {
    await this.stop();
    this.start();
  }

  /** Chamada autenticada. O token nunca sai desta classe. */
  async fetch(pathAndQuery: string, init: RequestInit = {}): Promise<Response> {
    if (!this.connection) return new Response(null, { status: 503 });
    const headers = new Headers(init.headers);
    headers.set('Authorization', `Bearer ${this.connection.token}`);
    return fetch(this.connection.origin + pathAndQuery, { ...init, headers, redirect: 'error' });
  }

  private setState(state: BackendState): void {
    this.current = state;
    this.options.onState(state);
  }
}
