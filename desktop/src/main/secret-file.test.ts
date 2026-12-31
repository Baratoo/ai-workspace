import { mkdtempSync, mkdirSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { loadDataKey, SecretFile } from './secret-file';

const storage = vi.hoisted(() => ({
  isAsyncEncryptionAvailable: vi.fn(async () => true),
  encryptStringAsync: vi.fn(async (text: string) => Buffer.from(`cifrado:${text}`)),
  decryptStringAsync: vi.fn(async (data: Buffer) => {
    const text = data.toString();
    if (!text.startsWith('cifrado:')) throw new Error('outra máquina');
    return { result: text.slice(8), shouldReEncrypt: false };
  }),
}));
vi.mock('electron', () => ({ safeStorage: storage }));

let folder: string;
let file: SecretFile;
beforeEach(() => {
  folder = mkdtempSync(join(tmpdir(), 'aiw-segredo-'));
  file = new SecretFile(join(folder, 'chave'), () => undefined);
});
afterEach(() => rmSync(folder, { recursive: true }));

it('cria a chave uma vez e a reaproveita', async () => {
  const key = await loadDataKey(file);
  expect(await loadDataKey(file)).toBe(key);
});

it('não troca a chave por uma falha passageira', async () => {
  mkdirSync(join(folder, 'chave')); // existe, mas a leitura falha
  await expect(loadDataKey(file)).rejects.toThrow(/não pôde ser lido/);
  rmSync(join(folder, 'chave'), { recursive: true });

  const key = await loadDataKey(file);
  storage.isAsyncEncryptionAvailable.mockResolvedValueOnce(false);
  await expect(loadDataKey(file)).rejects.toThrow(/não está disponível/);
  expect(await loadDataKey(file)).toBe(key);
});

it('usa a chave mesmo se renovar a proteção falhar', async () => {
  const key = await loadDataKey(file);
  storage.decryptStringAsync.mockResolvedValueOnce({ result: key, shouldReEncrypt: true });
  storage.encryptStringAsync.mockRejectedValueOnce(new Error('disco cheio'));
  expect(await loadDataKey(file)).toBe(key);
  expect(readdirSync(folder)).toEqual(['chave']);
});

it('guarda à parte, sem sobrescrever, o que é de outro computador', async () => {
  for (const content of ['primeira', 'segunda']) {
    writeFileSync(join(folder, 'chave'), content);
    await loadDataKey(file);
    await new Promise((resolve) => setTimeout(resolve, 5));
  }
  expect(readdirSync(folder).filter((name) => name.includes('ilegivel'))).toHaveLength(2);
});
