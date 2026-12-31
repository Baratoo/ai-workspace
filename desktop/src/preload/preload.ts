import { contextBridge, ipcRenderer, type IpcRendererEvent } from 'electron';
import { channels, type BackendState, type DesktopBridge } from '../shared/bridge';

const bridge: DesktopBridge = {
  getBackendState: () => ipcRenderer.invoke(channels.getBackendState),
  onBackendState: (listener) => {
    const handler = (_event: IpcRendererEvent, state: BackendState) => listener(state);
    ipcRenderer.on(channels.backendState, handler);
    return () => ipcRenderer.off(channels.backendState, handler);
  },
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
  openGitHub: (url) => ipcRenderer.invoke(channels.openGitHub, url),
  openLogs: () => ipcRenderer.invoke(channels.openLogs),
};

contextBridge.exposeInMainWorld('desktop', bridge);
