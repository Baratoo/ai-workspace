import { expect } from '@playwright/test';
import { spawnSync } from 'node:child_process';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { addProject, forceKill, test } from './app';

test.skip(process.platform !== 'win32', 'abre programas do Windows');

/** PowerShell aberto pelo teste: janelas criadas depois do início, com o argumento fixo. */
const terminals = () =>
  spawnSync(
    'powershell.exe',
    [
      '-NoProfile',
      '-Command',
      "Get-CimInstance Win32_Process -Filter \"Name='powershell.exe'\" | Where-Object { $_.CommandLine -match 'powershell.exe\"?\\s+-NoExit\\s*$' } | ForEach-Object { $_.ProcessId }",
    ],
    { encoding: 'utf8' },
  )
    .stdout.split(/\s+/)
    .filter(Boolean)
    .map(Number);

test('abre o PowerShell sem interpretar o nome da pasta', async ({ running, temp }) => {
  const project = join(temp, 'a & calc & b %PATH%');
  mkdirSync(project);
  await addProject(running, project);
  const before = terminals();
  await running.page.getByRole('button', { name: 'PowerShell' }).click();
  let opened: number[] = [];
  await expect
    .poll(() => (opened = terminals().filter((pid) => !before.includes(pid))).length, {
      timeout: 15_000,
    })
    .toBe(1);
  await expect(running.page.getByRole('alert')).toHaveCount(0);
  opened.forEach(forceKill);
});

test('recusa programa ou projeto desconhecido', async ({ running: { page } }) => {
  await expect(page.getByText('Serviço local ativo')).toBeVisible({ timeout: 30_000 });
  const answers = await page.evaluate(async () => {
    const { desktop } = window as unknown as {
      desktop: { openProject(id: string, program: string): Promise<string | undefined> };
    };
    const unknown = '3f0c1f6e-8f5d-4a4b-9a51-0d3c5d1f2a77';
    return [
      await desktop.openProject(unknown, 'explorer'),
      await desktop.openProject('../../system/status', 'explorer'),
      await desktop.openProject(unknown, 'constructor'),
    ];
  });
  expect(answers).toEqual([
    'Projeto não encontrado.',
    'Programa não encontrado neste computador.',
    'Programa não encontrado neste computador.',
  ]);
});
