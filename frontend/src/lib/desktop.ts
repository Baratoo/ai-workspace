import type { DesktopBridge } from '../../../desktop/src/shared/bridge';

export type {
  AuthorizedDirectory,
  BackendState,
  DesktopBridge,
} from '../../../desktop/src/shared/bridge';

declare global {
  interface Window {
    desktop: DesktopBridge;
  }
}
