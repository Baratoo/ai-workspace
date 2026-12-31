import type { GitHubState } from '../shared/bridge';
import type { Log } from './log';

/** O usuário confirma o código aqui; ver "Using the device flow" na documentação do GitHub. */
const DEVICE_GRANT = 'urn:ietf:params:oauth:grant-type:device_code';
/** Folga para o token não vencer no meio de uma consulta. */
const RENEW_BEFORE_MS = 5 * 60_000;

interface Session {
  clientId: string;
  login: string;
  accessToken: string;
  /** Nulos quando o App foi cadastrado sem vencimento de tokens. */
  expiresAt: number | null;
  refreshToken: string | null;
}

/** Arquivo cifrado; ver `secret-file.ts`. */
interface Secret {
  read(): Promise<string | undefined>;
  write(text: string): Promise<void>;
  remove(): Promise<void>;
}

export interface GitHubAccountOptions {
  secret: Secret;
  /** Identificador público do GitHub App; não é segredo. */
  clientId: { get: () => string | null; set: (value: string) => void };
  fetch: (url: string, init: RequestInit) => Promise<Response>;
  log: Log;
  onState: (state: GitHubState) => void;
  /** Só trocados nos testes. */
  loginUrl?: string | undefined;
  apiUrl?: string | undefined;
}

/** O GitHub recusou, e a mensagem pode ser mostrada como está. */
class Refused extends Error {}

const messages: Record<string, string> = {
  access_denied: 'A autorização foi negada no GitHub.',
  expired_token: 'O código venceu. Peça um novo.',
  device_flow_disabled:
    'O login por código está desligado neste GitHub App. Marque "Enable Device Flow" no cadastro dele.',
  incorrect_client_credentials: 'O GitHub não reconhece este Client ID.',
};
const UNEXPECTED = 'O GitHub não respondeu como esperado. Tente de novo em instantes.';

/**
 * Conta do GitHub: login por código, guarda cifrada e renovação do token.
 *
 * O token só sai daqui para o cabeçalho de uma consulta. A interface recebe apenas o estado.
 */
export class GitHubAccount {
  private session: Session | undefined;
  private current: GitHubState;
  private attempt: AbortController | undefined;
  private renewal: Promise<void> | undefined;

  constructor(private readonly options: GitHubAccountOptions) {
    this.current = this.disconnected();
  }

  get state(): GitHubState {
    return this.current;
  }

  async load(): Promise<void> {
    const text = await this.options.secret.read();
    if (!text) return;
    try {
      this.session = JSON.parse(text) as Session;
      this.announceConnected();
    } catch {
      await this.options.secret.remove();
    }
  }

  /** Pede o código e passa a esperar, em segundo plano, a confirmação no navegador. */
  async connect(clientId: unknown): Promise<void> {
    if (this.session) return;
    this.attempt?.abort();
    if (typeof clientId !== 'string' || !/^[A-Za-z0-9._-]{10,60}$/.test(clientId)) {
      this.setState(this.disconnected('O Client ID é inválido. Copie-o da página do GitHub App.'));
      return;
    }
    const attempt = new AbortController();
    this.attempt = attempt;
    try {
      const answer = await this.login('/login/device/code', {
        client_id: clientId,
        // Pede um token que vence, mesmo que o App não exija; não concede permissão alguma.
        scope: 'offline_access',
      });
      if (attempt.signal.aborted) return;
      requireAccepted(answer);
      const code = text(answer, 'device_code');
      const expiresAt = Date.now() + number(answer, 'expires_in') * 1000;
      const userCode = text(answer, 'user_code');
      this.options.clientId.set(clientId);
      this.setState({ status: 'pending', userCode, expiresAt: new Date(expiresAt).toISOString() });
      void this.wait(clientId, code, number(answer, 'interval'), expiresAt, attempt.signal);
    } catch (error) {
      this.fail(attempt.signal, error);
    }
  }

  cancel(): void {
    if (!this.attempt) return;
    this.attempt.abort();
    this.attempt = undefined;
    if (!this.session) this.setState(this.disconnected());
  }

  /** Apaga o token deste computador. Revogar exige o segredo do App, então é feito no GitHub. */
  async disconnect(): Promise<void> {
    this.attempt?.abort();
    this.session = undefined;
    await this.options.secret.remove();
    this.setState(this.disconnected());
  }

  /** Token válido para uma consulta, ou nada sem conta conectada. */
  async token(): Promise<string | undefined> {
    const session = this.session;
    if (!session) return undefined;
    if (session.expiresAt !== null && session.expiresAt - Date.now() < RENEW_BEFORE_MS) {
      // O refresh token vale uma vez só: pedidos simultâneos esperam a mesma renovação.
      this.renewal ??= this.renew(session).finally(() => (this.renewal = undefined));
      await this.renewal;
    }
    return this.session?.accessToken;
  }

  private async wait(
    clientId: string,
    code: string,
    interval: number,
    expiresAt: number,
    signal: AbortSignal,
  ): Promise<void> {
    try {
      let seconds = interval;
      for (;;) {
        await pause(seconds * 1000, signal);
        if (signal.aborted) return;
        if (Date.now() >= expiresAt) throw new Refused(messages['expired_token']);
        const answer = await this.login('/login/oauth/access_token', {
          client_id: clientId,
          device_code: code,
          grant_type: DEVICE_GRANT,
        }).catch((error: unknown): Answer => {
          if (error instanceof Refused) throw error;
          return { error: 'authorization_pending' }; // queda de rede: o código continua valendo
        });
        if (signal.aborted) return;
        if (answer['error'] === 'authorization_pending') continue;
        if (answer['error'] === 'slow_down') {
          seconds = Math.max(seconds + 5, Number(answer['interval']) || 0);
          continue;
        }
        requireAccepted(answer);
        const session = await this.identify(clientId, answer);
        if (signal.aborted) return;
        await this.options.secret.write(JSON.stringify(session));
        if (signal.aborted) {
          await this.options.secret.remove();
          return;
        }
        this.session = session;
        this.attempt = undefined;
        this.announceConnected();
        return;
      }
    } catch (error) {
      this.fail(signal, error);
    }
  }

  private async identify(clientId: string, answer: Answer): Promise<Session> {
    const session = tokens(answer);
    const response = await this.options.fetch(`${this.api}/user`, {
      headers: {
        Accept: 'application/vnd.github+json',
        Authorization: `Bearer ${session.accessToken}`,
        'X-GitHub-Api-Version': '2026-03-10',
      },
      ...safely(),
    });
    if (!response.ok) throw new Refused(UNEXPECTED);
    return { clientId, login: text((await response.json()) as Answer, 'login'), ...session };
  }

  private async renew(session: Session): Promise<void> {
    try {
      const answer = session.refreshToken
        ? await this.login('/login/oauth/access_token', {
            client_id: session.clientId,
            grant_type: 'refresh_token',
            refresh_token: session.refreshToken,
          })
        : { error: 'expired_token' };
      if (this.session !== session) return; // desconectou enquanto renovava
      // Só uma recusa explícita encerra a conta; limite ou proxy no caminho é passageiro.
      if (typeof answer['error'] === 'string') {
        this.session = undefined;
        await this.options.secret.remove();
        this.setState(this.disconnected('O acesso ao GitHub venceu. Conecte a conta de novo.'));
        return;
      }
      const renewed = { ...session, ...tokens(answer) };
      this.session = renewed;
      await this.options.secret.write(JSON.stringify(renewed));
      if (this.session !== renewed) await this.options.secret.remove();
    } catch {
      // Segue com o token atual: se já venceu, a própria consulta explica a falha.
      this.options.log('github: a renovação do acesso não foi concluída');
    }
  }

  private async login(path: string, fields: Record<string, string>): Promise<Answer> {
    const response = await this.options.fetch(
      (this.options.loginUrl ?? 'https://github.com') + path,
      {
        method: 'POST',
        headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
        body: JSON.stringify(fields),
        ...safely(),
      },
    );
    // Um Client ID desconhecido responde 404 ao pedir o código.
    if (response.status === 404) throw new Refused(messages['incorrect_client_credentials']);
    if (response.status >= 500 || response.status === 429) throw new Error('indisponível');
    return (await response.json()) as Answer;
  }

  private fail(signal: AbortSignal, error: unknown): void {
    if (signal.aborted) return;
    this.attempt = undefined;
    // Só a mensagem conhecida: a original poderia citar dados da resposta.
    this.options.log(`github: a conexão falhou${error instanceof Refused ? ', recusada' : ''}`);
    this.setState(
      this.disconnected(
        error instanceof Refused && error.message
          ? error.message
          : 'Não foi possível falar com o GitHub ou guardar o acesso. Confira a internet e tente de novo.',
      ),
    );
  }

  private get api(): string {
    return this.options.apiUrl ?? 'https://api.github.com';
  }

  private disconnected(message?: string): GitHubState {
    return {
      status: 'disconnected',
      clientId: this.options.clientId.get(),
      message: message ?? null,
    };
  }

  private announceConnected(): void {
    const { login, clientId } = this.session!;
    this.setState({ status: 'connected', login, clientId });
  }

  private setState(state: GitHubState): void {
    this.current = state;
    this.options.onState(state);
  }
}

type Answer = Record<string, unknown>;

function requireAccepted(answer: Answer): void {
  if (answer['error'] !== undefined) {
    throw new Refused(messages[String(answer['error'])] ?? UNEXPECTED);
  }
}

const safely = (): RequestInit => ({
  redirect: 'error',
  credentials: 'omit',
  cache: 'no-store',
  signal: AbortSignal.timeout(20_000),
});

function text(answer: Answer, field: string): string {
  const value = answer[field];
  if (typeof value !== 'string' || value === '') throw new Refused(UNEXPECTED);
  return value;
}

function number(answer: Answer, field: string): number {
  const value = answer[field];
  if (typeof value !== 'number' || !(value > 0)) throw new Refused(UNEXPECTED);
  return value;
}

function tokens(answer: Answer): Pick<Session, 'accessToken' | 'expiresAt' | 'refreshToken'> {
  const expires = answer['expires_in'] !== undefined;
  return {
    accessToken: text(answer, 'access_token'),
    expiresAt: expires ? Date.now() + number(answer, 'expires_in') * 1000 : null,
    refreshToken: expires ? text(answer, 'refresh_token') : null,
  };
}

const pause = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve) => {
    if (signal.aborted) return resolve();
    const timer = setTimeout(resolve, ms);
    signal.addEventListener('abort', () => {
      clearTimeout(timer);
      resolve();
    });
  });
