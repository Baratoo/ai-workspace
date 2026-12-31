import { createRequire } from 'node:module';

/** O pacote baixa o Electron no primeiro uso; sem isto, testes paralelos disputariam o download. */
export default function prepareElectron(): void {
  createRequire(import.meta.url)('electron');
}
