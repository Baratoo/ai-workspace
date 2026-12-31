import {
  app,
  BrowserWindow,
  dialog,
  ipcMain,
  net,
  nativeTheme,
  protocol,
  session,
  shell,
} from 'electron';
import { join } from 'node:path';
import {
  channels,
  programs,
  type AuthorizedDirectory,
  type Choice,
  type OpenedImport,
  type Program,
  type Project,
  type ResourceRef,
} from '../shared/bridge';
import { APP_ORIGIN, bundledAssets, createAppProtocolHandler, UUID } from './app-protocol';
import { Backend } from './backend';
import {
  checkHttp,
  findClaude,
  missingFrom,
  registryPolicy,
  run as runCommand,
  statusLines,
} from './claude-command';
import { claudePaths } from './claude-paths';
import { GitHubAccount } from './github-account';
import { createLog } from './log';
import { Preferences } from './preferences';
import { isGitHubUrl } from './github-url';
import { findGit, findPrograms, openWith } from './programs';
import { loadDataKey, SecretFile } from './secret-file';

protocol.registerSchemesAsPrivileged([
  { scheme: 'app', privileges: { standard: true, secure: true, supportFetchAPI: true } },
]);
app.enableSandbox();

const repositoryRoot = join(__dirname, '../..');
/** Só no desenvolvimento: endereço do Vite para recarga instantânea. */
const devServer = app.isPackaged ? undefined : process.env['AIW_DEV_SERVER'];

if (!app.isPackaged && !app.commandLine.hasSwitch('user-data-dir')) {
  app.setPath('userData', join(app.getPath('appData'), 'AI Workspace Dev'));
}

if (app.requestSingleInstanceLock()) {
  void run();
} else {
  app.quit();
}

async function run(): Promise<void> {
  const dataDirectory = join(app.getPath('userData'), 'data');
  const logDirectory = join(dataDirectory, 'logs');
  const log = createLog(logDirectory);
  const claude = claudePaths(process.env, app.getPath('home'));
  const preferences = new Preferences(join(app.getPath('userData'), 'preferences.json'));
  let dataKey = '';
  const mainWindow = () => BrowserWindow.getAllWindows()[0];

  const backend: Backend = new Backend({
    ...(app.isPackaged ? packagedPaths() : developmentPaths()),
    dataDirectory,
    claude,
    dataKey: () => dataKey,
    gitPath: findGit(process.env),
    log,
    beforeReady: async () =>
      backend.fetch('/api/registry-policy', {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(await registryPolicy(process.env)),
      }),
    onState: (state) => mainWindow()?.webContents.send(channels.backendState, state),
  });

  // Só no desenvolvimento: os testes usam um GitHub falso.
  const githubUrl = app.isPackaged ? undefined : process.env['AIW_GITHUB_URL'];
  const github = new GitHubAccount({
    secret: new SecretFile(join(app.getPath('userData'), 'github-token'), log),
    clientId: {
      get: () => preferences.githubClientId,
      set: (value) => preferences.setGithubClientId(value),
    },
    // A rede do Electron respeita o proxy e os certificados do sistema.
    fetch: (url, init) => net.fetch(url, init),
    log,
    onState: (state) => mainWindow()?.webContents.send(channels.gitHub, state),
    loginUrl: githubUrl,
    apiUrl: githubUrl,
  });

  let stopped = false;
  app.on('before-quit', (event) => {
    if (stopped) return;
    event.preventDefault();
    void backend.stop().finally(() => {
      stopped = true;
      app.quit();
    });
  });
  app.on('window-all-closed', () => app.quit());
  app.on('second-instance', () => {
    const window = mainWindow();
    if (window?.isMinimized()) window.restore();
    window?.focus();
  });
  app.on('web-contents-created', (_event, contents) => {
    contents.setWindowOpenHandler(() => ({ action: 'deny' }));
    contents.on('will-navigate', (event) => event.preventDefault());
    contents.on('will-prevent-unload', (event) => {
      const window = BrowserWindow.fromWebContents(contents);
      const answer = window
        ? dialog.showMessageBoxSync(window, {
            type: 'warning',
            title: 'Texto não salvo',
            message: 'Há alterações não salvas em um arquivo.',
            detail: 'Se sair agora, elas serão perdidas.',
            buttons: ['Continuar editando', 'Sair sem salvar'],
            defaultId: 0,
            cancelId: 0,
            noLink: true,
          })
        : 1;
      if (answer === 1) event.preventDefault(); // aqui, prevenir significa permitir a saída
    });
    contents.on('will-attach-webview', (event) => event.preventDefault());
  });

  await app.whenReady();
  nativeTheme.themeSource = preferences.theme;
  session.defaultSession.setPermissionRequestHandler((_contents, _permission, grant) =>
    grant(false),
  );
  session.defaultSession.setPermissionCheckHandler(() => false);
  protocol.handle(
    'app',
    createAppProtocolHandler({
      callApi: (path, init) => backend.fetch(path, init),
      githubToken: () => github.token(),
      ...(devServer
        ? {
            assets: (url) => fetch(devServer + url.pathname + url.search),
            csp: developmentCsp(devServer),
          }
        : { assets: bundledAssets(join(__dirname, 'renderer')) }),
    }),
  );

  /** Registra um canal que só responde à janela do aplicativo. */
  const handle = <T>(channel: string, action: (...args: unknown[]) => T) =>
    ipcMain.handle(channel, (event, ...args: unknown[]) => {
      const frame = event.senderFrame;
      if (
        event.sender !== mainWindow()?.webContents ||
        frame?.parent ||
        frame?.origin !== APP_ORIGIN
      ) {
        throw new Error('Origem não autorizada');
      }
      return action(...args);
    });

  handle(channels.getBackendState, () => backend.state);
  handle(channels.restartBackend, () => backend.restart());
  handle(channels.openLogs, async () => {
    await shell.openPath(logDirectory);
  });
  handle(channels.addProject, () =>
    chooseFolder<Project>(mainWindow()!, backend, 'Adicionar projeto', '/api/projects/individual'),
  );
  handle(channels.addDirectory, () =>
    chooseFolder<AuthorizedDirectory>(
      mainWindow()!,
      backend,
      'Adicionar diretório com vários projetos',
      '/api/authorized-directories',
    ),
  );
  handle(channels.allowPersonalConfig, (write) =>
    allowPersonalConfig(mainWindow()!, backend, claude.home, write === true),
  );
  handle(channels.openLocalImport, (kind) => openLocalImport(mainWindow()!, backend, kind));
  handle(channels.exportResource, (resource) => exportResource(mainWindow()!, backend, resource));
  handle(channels.exportTemplate, (id, name) => exportTemplate(mainWindow()!, backend, id, name));
  handle(channels.importTemplate, () => importTemplate(mainWindow()!, backend));
  handle(channels.runMcp, (request) => runMcp(mainWindow()!, backend, request));
  handle(channels.findMissing, (variables, commands) =>
    missingFrom(process.env, texts(variables), texts(commands)),
  );
  handle(channels.getTheme, () => preferences.theme);
  handle(channels.setTheme, (theme) => {
    nativeTheme.themeSource = preferences.setTheme(theme);
    return preferences.theme;
  });
  handle(channels.getGitHub, () => github.state);
  handle(channels.connectGitHub, (clientId) => github.connect(clientId));
  handle(channels.cancelGitHub, () => github.cancel());
  handle(channels.disconnectGitHub, () => github.disconnect());
  handle(channels.openGitHub, async (url) => {
    if (isGitHubUrl(url)) await shell.openExternal(url);
  });
  const programPaths = findPrograms(process.env);
  handle(channels.getPrograms, () => Object.keys(programPaths) as Program[]);
  handle(channels.openProject, (projectId, program) =>
    openProject(backend, programPaths, projectId, program),
  );

  try {
    dataKey = await loadDataKey(new SecretFile(join(app.getPath('userData'), 'data-key'), log));
  } catch (error) {
    // Sem a chave o serviço não abre, e a interface explica: melhor que guardar versões às claras.
    log(`chave de dados: ${(error as Error).message}`);
  }
  await github.load().catch((error: Error) => log(`github: ${error.message}`));
  backend.start();
  await createWindow().loadURL(`${APP_ORIGIN}/`);
}

function createWindow(): BrowserWindow {
  const window = new BrowserWindow({
    width: 1200,
    height: 760,
    minWidth: 820,
    minHeight: 520,
    show: false,
    autoHideMenuBar: true,
    backgroundColor: nativeTheme.shouldUseDarkColors ? '#151617' : '#fbfbfa',
    webPreferences: {
      preload: join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      devTools: !app.isPackaged,
    },
  });
  window.removeMenu();
  window.once('ready-to-show', () => window.show());
  return window;
}

/** A pasta sai do seletor nativo direto para o backend; a interface só recebe o resultado. */
async function chooseFolder<T>(
  window: BrowserWindow,
  backend: Backend,
  title: string,
  route: string,
): Promise<Choice<T>> {
  const { canceled, filePaths } = await dialog.showOpenDialog(window, {
    title,
    buttonLabel: 'Adicionar',
    properties: ['openDirectory'],
  });
  if (canceled || !filePaths[0]) return { status: 'cancelled' };
  return post<T>(backend, route, { path: filePaths[0] });
}

/** A pasta pessoal não passa pelo seletor, então o consentimento também precisa ser nativo. */
async function allowPersonalConfig(
  window: BrowserWindow,
  backend: Backend,
  home: string,
  write: boolean,
): Promise<Choice<null>> {
  const { response } = await dialog.showMessageBox(window, {
    type: 'question',
    title: 'Configuração pessoal',
    message: write
      ? 'Permitir que o aplicativo altere sua configuração pessoal do Claude Code?'
      : 'Permitir a leitura da sua configuração pessoal do Claude Code?',
    detail: write
      ? `Skills, subagents, rules e ajustes em ${home} poderão ser criados, alterados e removidos. ` +
        'Eles valem para todos os seus projetos. Cada mudança é mostrada antes e pode ser desfeita.'
      : `O aplicativo vai ler ${home} e os servidores MCP de .claude.json. ` +
        'Nada é alterado, e senhas e tokens não são exibidos.',
    buttons: ['Permitir', 'Cancelar'],
    defaultId: 1,
    cancelId: 1,
    noLink: true,
  });
  if (response !== 0) return { status: 'cancelled' };
  const answer = await backend.fetch(`/api/personal-config${write ? '/write' : ''}`, {
    method: 'POST',
  });
  return answer.ok
    ? { status: 'done', value: null }
    : { status: 'rejected', message: await problem(answer) };
}

async function openLocalImport(
  window: BrowserWindow,
  backend: Backend,
  kind: unknown,
): Promise<Choice<OpenedImport>> {
  const folder = kind === 'SKILL';
  const { canceled, filePaths } = await dialog.showOpenDialog(window, {
    title: folder ? 'Escolher a pasta da Skill' : 'Escolher o arquivo',
    buttonLabel: 'Inspecionar',
    properties: [folder ? 'openDirectory' : 'openFile'],
    ...(!folder && { filters: [{ name: 'Markdown', extensions: ['md'] }] }),
  });
  if (canceled || !filePaths[0]) return { status: 'cancelled' };
  return post<OpenedImport>(backend, '/api/imports/local', { kind, path: filePaths[0] });
}

/** Só para sugerir no diálogo. */
const fileName = (text: string) => text.replace(/[<>:"/|?*\\]/g, '').slice(0, 80);

async function exportResource(
  window: BrowserWindow,
  backend: Backend,
  resource: unknown,
): Promise<Choice<null>> {
  // Só para sugerir o nome; quem valida o endereço é o backend.
  const { kind, path } = (resource ?? {}) as Partial<ResourceRef>;
  const name = fileName(
    String(path ?? 'recurso')
      .split('/')
      .at(-1)!,
  );
  const { canceled, filePath } = await dialog.showSaveDialog(window, {
    title: 'Exportar',
    defaultPath: kind === 'SKILL' ? `${name}.zip` : name,
    filters: [
      kind === 'SKILL'
        ? { name: 'Skill em ZIP', extensions: ['zip'] }
        : { name: 'Markdown', extensions: ['md'] },
    ],
  });
  if (canceled || !filePath) return { status: 'cancelled' };
  return post<null>(backend, '/api/resources/export', { ref: resource, destination: filePath });
}

const templateFilter = [{ name: 'Template do AI Workspace', extensions: ['json'] }];

async function exportTemplate(
  window: BrowserWindow,
  backend: Backend,
  id: unknown,
  name: unknown,
): Promise<Choice<null>> {
  if (typeof id !== 'string' || !new RegExp(`^${UUID}$`).test(id)) {
    return { status: 'rejected', message: 'Template não encontrado.' };
  }
  const { canceled, filePath } = await dialog.showSaveDialog(window, {
    title: 'Exportar template',
    defaultPath: `${fileName(String(name ?? 'template'))}.json`,
    filters: templateFilter,
  });
  if (canceled || !filePath) return { status: 'cancelled' };
  return post<null>(backend, `/api/templates/${id}/export`, { destination: filePath });
}

async function importTemplate(
  window: BrowserWindow,
  backend: Backend,
): Promise<Choice<{ id: string }>> {
  const { canceled, filePaths } = await dialog.showOpenDialog(window, {
    title: 'Importar template',
    buttonLabel: 'Importar',
    properties: ['openFile'],
    filters: templateFilter,
  });
  if (canceled || !filePaths[0]) return { status: 'cancelled' };
  return post<{ id: string }>(backend, '/api/templates/import', { path: filePaths[0] });
}

const texts = (value: unknown): string[] =>
  Array.isArray(value) ? value.filter((item) => typeof item === 'string').slice(0, 200) : [];

/**
 * O backend valida e monta os argumentos; aqui o usuário vê o que será executado e confirma. O
 * `~/.claude.json` só é alterado pelo próprio Claude Code.
 */
async function runMcp(
  window: BrowserWindow,
  backend: Backend,
  request: unknown,
): Promise<Choice<string>> {
  const prepared = await post<{
    arguments: string[];
    directory: string;
    summary: string;
    url: string | null;
  }>(backend, '/api/config/mcp/command', request);
  if (prepared.status !== 'done') return prepared;
  const { arguments: args, directory, summary, url } = prepared.value;
  const action = (request as { action: string }).action;
  const claude = url === null ? findClaude(process.env, app.getPath('home')) : undefined;
  if (url === null && !claude) {
    return {
      status: 'rejected',
      message: `O Claude Code não foi encontrado neste computador. Rode no terminal: ${summary}`,
    };
  }
  const { response } = await dialog.showMessageBox(window, {
    type: 'question',
    title: 'Servidor MCP',
    message:
      action === 'check'
        ? 'Testar a conexão com este servidor?'
        : action === 'add'
          ? 'Adicionar este servidor à sua configuração do Claude Code?'
          : 'Remover este servidor da sua configuração do Claude Code?',
    detail:
      url === null
        ? `Será executado em ${directory}:\n\n${summary}\n\n` +
          (action === 'check'
            ? 'O Claude Code vai iniciar o programa do servidor ou acessar o endereço dele, com as suas credenciais.'
            : action === 'remove'
              ? 'Se for um servidor remoto, o login guardado para ele também é apagado. O aplicativo não desfaz esta ação.'
              : 'O aplicativo não desfaz esta ação, mas o servidor pode ser removido depois.')
        : `Um pedido será enviado para:\n\n${url}\n\nNenhuma credencial vai junto.`,
    buttons: [
      action === 'check' ? 'Testar' : action === 'add' ? 'Adicionar' : 'Remover',
      'Cancelar',
    ],
    defaultId: 1,
    cancelId: 1,
    noLink: true,
  });
  if (response !== 0) return { status: 'cancelled' };
  if (url !== null) return { status: 'done', value: await checkHttp(url) };
  const { ok, output } = await runCommand(claude!, args, directory);
  if (action === 'check') {
    return {
      status: 'done',
      value: statusLines(output) ?? 'O Claude Code não informou a situação do servidor.',
    };
  }
  return ok
    ? { status: 'done', value: action === 'add' ? 'Servidor adicionado.' : 'Servidor removido.' }
    : {
        status: 'rejected',
        message: `O Claude Code recusou o comando. Rode no terminal para ver o motivo: ${summary}`,
      };
}

/** Pedido do processo principal ao backend, com o resultado no formato da interface. */
async function post<T>(backend: Backend, route: string, body: unknown): Promise<Choice<T>> {
  const response = await backend.fetch(route, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  if (!response.ok) return { status: 'rejected', message: await problem(response) };
  return {
    status: 'done',
    value: (response.status === 204 ? null : await response.json()) as T,
  };
}

async function openProject(
  backend: Backend,
  programPaths: ReturnType<typeof findPrograms>,
  projectId: unknown,
  program: unknown,
): Promise<string | undefined> {
  const chosen = programs.find((name) => name === program);
  const executable = chosen && programPaths[chosen];
  if (!executable || typeof projectId !== 'string' || !new RegExp(`^${UUID}$`).test(projectId)) {
    return 'Programa não encontrado neste computador.';
  }
  const response = await backend.fetch(`/api/projects/${projectId}/location`);
  if (!response.ok) return problem(response);
  const { path } = (await response.json()) as { path: string };
  try {
    if (chosen === 'explorer') {
      // O explorer.exe interpreta vírgulas no argumento; a API recebe o caminho inteiro.
      return (await shell.openPath(path)) === '' ? undefined : 'Não foi possível abrir a pasta.';
    }
    await openWith(chosen, executable, path, process.env);
    return undefined;
  } catch {
    return 'Não foi possível abrir o programa.';
  }
}

async function problem(response: Response): Promise<string> {
  const body = (await response.json().catch(() => ({}))) as { detail?: string };
  return body.detail ?? 'O serviço local não respondeu como esperado.';
}

function packagedPaths() {
  const backendDirectory = join(process.resourcesPath, 'backend');
  return {
    javaPath: join(process.resourcesPath, 'runtime/bin', javaExecutable()),
    jarPath: join(backendDirectory, 'ai-workspace-backend.jar'),
    workingDirectory: backendDirectory,
  };
}

function developmentPaths() {
  return {
    javaPath: join(repositoryRoot, '.tools/jdk-25/bin', javaExecutable()),
    jarPath: join(repositoryRoot, 'backend/target/ai-workspace-backend.jar'),
    workingDirectory: join(repositoryRoot, 'backend/target'),
    // Só no desenvolvimento: os testes usam um GitHub falso.
    githubUrl: process.env['AIW_GITHUB_URL'],
  };
}

function javaExecutable(): string {
  return process.platform === 'win32' ? 'java.exe' : 'java';
}

function developmentCsp(server: string): string {
  const socket = server.replace('http:', 'ws:');
  return `default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self' ${socket}`;
}
