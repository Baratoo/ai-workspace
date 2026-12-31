import type { DesktopBridge } from '../../../desktop/src/shared/bridge';

export type {
  AuthorizedDirectory,
  BackendState,
  Choice,
  OpenedImport,
  DesktopBridge,
  Program,
  Project,
  RepositoryInfo,
  ResourceKind,
  ResourceRef,
  Scope,
  Theme,
} from '../../../desktop/src/shared/bridge';

declare global {
  interface Window {
    desktop: DesktopBridge;
  }
}
