import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { expect, it } from 'vitest';
import { findPrograms } from './programs';

it('encontra só programas instalados e prefere o IntelliJ mais novo', () => {
  const base = mkdtempSync(join(tmpdir(), 'aiw-programas-'));
  const create = (...path: string[]) => {
    const file = join(base, ...path);
    mkdirSync(join(file, '..'), { recursive: true });
    writeFileSync(file, '');
    return file;
  };
  const explorer = create('Windows', 'explorer.exe');
  create('Arquivos', 'JetBrains', 'IntelliJ IDEA 2026.1.3', 'bin', 'idea64.exe');
  const newest = create('Arquivos', 'JetBrains', 'IntelliJ IDEA 2026.10', 'bin', 'idea64.exe');

  const programs = findPrograms({
    SystemRoot: join(base, 'Windows'),
    ProgramFiles: join(base, 'Arquivos'),
    LOCALAPPDATA: join(base, 'Local'),
  });
  expect(programs).toEqual({ explorer, intellij: newest });
  expect(findPrograms({})).toEqual({});
});
