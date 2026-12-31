import { contextBridge, ipcRenderer, type IpcRendererEvent } from 'electron';
import { channels, type DesktopBridge } from '../shared/bridge';

function listen<T>(channel: string, listener: (state: T) => void): () => void {
  const handler = (_event: IpcRendererEvent, state: T) => listener(state);
  ipcRenderer.on(channel, handler);
  return () => ipcRenderer.off(channel, handler);
}

const bridge: DesktopBridge = {
  getBackendState: () => ipcRenderer.invoke(channels.getBackendState),
  onBackendState: (listener) => listen(channels.backendState, listener),
  restartBackend: () => ipcRenderer.invoke(channels.restartBackend),
  addProject: () => ipcRenderer.invoke(channels.addProject),
  addDirectory: () => ipcRenderer.invoke(channels.addDirectory),
  allowPersonalConfig: (write) => ipcRenderer.invoke(channels.allowPersonalConfig, write),
  runMcp: (request) => ipcRenderer.invoke(channels.runMcp, request),
  findMissing: (variables, commands) =>
    ipcRenderer.invoke(channels.findMissing, variables, commands),
  getTheme: () => ipcRenderer.invoke(channels.getTheme),
  setTheme: (theme) => ipcRenderer.invoke(channels.setTheme, theme),
  openLocalImport: (kind) => ipcRenderer.invoke(channels.openLocalImport, kind),
  exportResource: (resource) => ipcRenderer.invoke(channels.exportResource, resource),
  exportTemplate: (id, name) => ipcRenderer.invoke(channels.exportTemplate, id, name),
  importTemplate: () => ipcRenderer.invoke(channels.importTemplate),
  getPrograms: () => ipcRenderer.invoke(channels.getPrograms),
  openProject: (projectId, program) => ipcRenderer.invoke(channels.openProject, projectId, program),
  getGitHub: () => ipcRenderer.invoke(channels.getGitHub),
  onGitHub: (listener) => listen(channels.gitHub, listener),
  connectGitHub: (clientId) => ipcRenderer.invoke(channels.connectGitHub, clientId),
  cancelGitHub: () => ipcRenderer.invoke(channels.cancelGitHub),
  disconnectGitHub: () => ipcRenderer.invoke(channels.disconnectGitHub),
  openGitHub: (url) => ipcRenderer.invoke(channels.openGitHub, url),
  openLogs: () => ipcRenderer.invoke(channels.openLogs),
};

contextBridge.exposeInMainWorld('desktop', bridge);
