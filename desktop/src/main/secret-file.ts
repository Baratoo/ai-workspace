import { safeStorage } from 'electron';
import { randomBytes } from 'node:crypto';
import { existsSync } from 'node:fs';
import { mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';
import type { Log } from './log';

/** Texto secreto em arquivo, cifrado pelo Windows (DPAPI) para o usuário atual. */
export class SecretFile {
  constructor(
    private readonly path: string,
    private readonly log: Log,
  ) {}

  /** Nada se o arquivo não existe ou não pode mais ser aberto neste computador. */
  async read(): Promise<string | undefined> {
    if (!existsSync(this.path)) return undefined;
    try {
      const { result, shouldReEncrypt } = await safeStorage.decryptStringAsync(
        await readFile(this.path),
      );
      if (shouldReEncrypt) await this.write(result);
      return result;
    } catch {
      this.log('segredo: arquivo ilegível, guardado à parte');
      await rename(this.path, `${this.path}.ilegivel`).catch(() => undefined);
      return undefined;
    }
  }

  async write(text: string): Promise<void> {
    if (!(await safeStorage.isAsyncEncryptionAvailable())) {
      throw new Error('A proteção de segredos do sistema não está disponível');
    }
    await mkdir(dirname(this.path), { recursive: true });
    const temporary = `${this.path}.tmp`;
    await writeFile(temporary, await safeStorage.encryptStringAsync(text));
    await rename(temporary, this.path);
  }

  async remove(): Promise<void> {
    await rm(this.path, { force: true });
  }
}

/** Chave que cifra as versões guardadas de arquivos do usuário. Criada na primeira abertura. */
export async function loadDataKey(file: SecretFile): Promise<string> {
  const known = await file.read();
  if (known) return known;
  const key = randomBytes(32).toString('base64');
  await file.write(key);
  return key;
}
