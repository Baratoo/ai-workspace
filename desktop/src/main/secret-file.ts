import { safeStorage } from 'electron';
import { randomBytes } from 'node:crypto';
import { mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';
import type { Log } from './log';

/** Texto secreto em arquivo, cifrado pelo Windows (DPAPI) para o usuário atual. */
export class SecretFile {
  constructor(
    private readonly path: string,
    private readonly log: Log,
  ) {}

  /**
   * Nada se o arquivo não existe ou foi cifrado por outro usuário ou computador; neste caso, ele é
   * guardado à parte. Falha passageira, como arquivo em uso, é erro: tratá-la como "não existe"
   * faria criar outra chave e perder o acesso ao que a primeira cifrou.
   */
  async read(): Promise<string | undefined> {
    let encrypted: Buffer;
    try {
      encrypted = await readFile(this.path);
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code === 'ENOENT') return undefined;
      throw new Error('O arquivo protegido não pôde ser lido agora', { cause: error });
    }
    await this.requireProtection();
    let opened: { result: string; shouldReEncrypt: boolean };
    try {
      opened = await safeStorage.decryptStringAsync(encrypted);
    } catch {
      this.log('segredo: arquivo ilegível, guardado à parte');
      await rename(this.path, `${this.path}.ilegivel-${Date.now()}`);
      return undefined;
    }
    if (opened.shouldReEncrypt) {
      await this.write(opened.result).catch(() =>
        this.log('segredo: a proteção não foi renovada; fica para a próxima abertura'),
      );
    }
    return opened.result;
  }

  private async requireProtection(): Promise<void> {
    if (!(await safeStorage.isAsyncEncryptionAvailable())) {
      throw new Error('A proteção de segredos do sistema não está disponível');
    }
  }

  async write(text: string): Promise<void> {
    await this.requireProtection();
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
