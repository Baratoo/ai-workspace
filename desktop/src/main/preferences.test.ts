import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, beforeEach, expect, it } from 'vitest';
import { Preferences } from './preferences';

let folder: string;
beforeEach(() => (folder = mkdtempSync(join(tmpdir(), 'aiw-preferencias-'))));
afterEach(() => rmSync(folder, { recursive: true }));

it('lembra o tema e ignora valores desconhecidos', () => {
  const file = join(folder, 'preferences.json');
  const preferences = new Preferences(file);
  expect(preferences.theme).toBe('system');
  expect(preferences.setTheme('dark')).toBe('dark');
  expect(preferences.setTheme('neon')).toBe('dark');
  preferences.setGithubClientId('Iv23li');
  preferences.setTheme('light');
  expect(new Preferences(file).theme).toBe('light');
  expect(new Preferences(file).githubClientId).toBe('Iv23li');
  writeFileSync(file, '{quebrado');
  expect(new Preferences(file).theme).toBe('system');
});
