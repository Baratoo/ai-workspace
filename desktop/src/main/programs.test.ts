import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, delimiter, join, relative } from 'node:path';
import { afterEach, expect, it } from 'vitest';
import { findGit, findPrograms } from './programs';

let created: string[] = [];
const temporary = () => {
  const folder = mkdtempSync(join(tmpdir(), 'aiw-programas-'));
  created.push(folder);
  return folder;
};
afterEach(() => {
  created.forEach((folder) => rmSync(folder, { recursive: true }));
  created = [];
});

it('encontra só programas instalados e prefere o IntelliJ mais novo', () => {
  const base = temporary();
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

it('procura o Git só em pastas absolutas do PATH', () => {
  const base = temporary();
  const git = join(base, process.platform === 'win32' ? 'git.exe' : 'git');
  writeFileSync(git, '');
  expect(findGit({ PATH: ['.', 'bin', base].join(delimiter) })).toBe(git);

  // Mesmo disco do teste, para que o caminho seja de fato relativo.
  const near = mkdtempSync(join(process.cwd(), 'node_modules/.aiw-git-'));
  try {
    writeFileSync(join(near, basename(git)), '');
    expect(findGit({ PATH: near })).toBeDefined();
    expect(findGit({ PATH: relative(process.cwd(), near) })).toBeUndefined();
  } finally {
    rmSync(near, { recursive: true });
  }
  expect(findGit({})).toBeUndefined();
});
