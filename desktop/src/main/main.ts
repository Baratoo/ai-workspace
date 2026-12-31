import {
  app,
  BrowserWindow,
  dialog,
  ipcMain,
  nativeTheme,
  protocol,
  session,
  shell,
} from 'electron';
import { join } from 'node:path';
import { channels, type AuthorizedDirectory, type ChooseDirectoryResult } from '../shared/bridge';
import { APP_ORIGIN, bundledAssets, createAppProtocolHandler } from './app-protocol';
import { Backend } from './backend';
import { createLog } from './log';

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
  const mainWindow = () => BrowserWindow.getAllWindows()[0];

  const backend = new Backend({
    ...(app.isPackaged ? packagedPaths() : developmentPaths()),
    dataDirectory,
    log,
    onState: (state) => mainWindow()?.webContents.send(channels.backendState, state),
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
    contents.on('will-attach-webview', (event) => event.preventDefault());
  });

  await app.whenReady();
  session.defaultSession.setPermissionRequestHandler((_contents, _permission, grant) =>
    grant(false),
  );
  session.defaultSession.setPermissionCheckHandler(() => false);
  protocol.handle(
    'app',
    createAppProtocolHandler({
      callApi: (path, init) => backend.fetch(path, init),
      ...(devServer
        ? {
            assets: (url) => fetch(devServer + url.pathname + url.search),
            csp: developmentCsp(devServer),
          }
        : { assets: bundledAssets(join(__dirname, 'renderer')) }),
    }),
  );

  /** Registra um canal que só responde à janela do aplicativo. */
  const handle = <T>(channel: string, action: () => T) =>
    ipcMain.handle(channel, (event) => {
      const frame = event.senderFrame;
      if (
        event.sender !== mainWindow()?.webContents ||
        frame?.parent ||
        frame?.origin !== APP_ORIGIN
      ) {
        throw new Error('Origem não autorizada');
      }
      return action();
    });

  handle(channels.getBackendState, () => backend.state);
  handle(channels.restartBackend, () => backend.restart());
  handle(channels.openLogs, async () => {
    await shell.openPath(logDirectory);
  });
  handle(channels.chooseDirectory, () => chooseDirectory(mainWindow()!, backend));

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

async function chooseDirectory(
  window: BrowserWindow,
  backend: Backend,
): Promise<ChooseDirectoryResult> {
  const { canceled, filePaths } = await dialog.showOpenDialog(window, {
    title: 'Autorizar pasta',
    buttonLabel: 'Autorizar',
    properties: ['openDirectory'],
  });
  if (canceled || !filePaths[0]) return { status: 'cancelled' };
  const response = await backend.fetch('/api/authorized-directories', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ path: filePaths[0] }),
  });
  if (response.ok) {
    return { status: 'authorized', directory: (await response.json()) as AuthorizedDirectory };
  }
  const problem = (await response.json().catch(() => ({}))) as { detail?: string };
  return { status: 'rejected', message: problem.detail ?? 'Não foi possível autorizar a pasta.' };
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
  };
}

function javaExecutable(): string {
  return process.platform === 'win32' ? 'java.exe' : 'java';
}

function developmentCsp(server: string): string {
  const socket = server.replace('http:', 'ws:');
  return `default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self' ${socket}`;
}
