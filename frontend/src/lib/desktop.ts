import type { DesktopBridge } from '../../../desktop/src/shared/bridge';

export type {
  AuthorizedDirectory,
  BackendState,
  Choice,
  DesktopBridge,
  Program,
  Project,
} from '../../../desktop/src/shared/bridge';

declare global {
  interface Window {
    desktop: DesktopBridge;
  }
}
