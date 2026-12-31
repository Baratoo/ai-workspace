import { expect } from '@playwright/test';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { addProject, test } from './app';

test('edita, resolve mudança externa, restaura e protege texto não salvo', async ({
  running,
  temp,
}) => {
  const { app, page } = running;
  const project = join(temp, 'app');
  const file = join(project, 'CLAUDE.md');
  mkdirSync(project);
  writeFileSync(file, '# Regras\r\noriginal\r\n');
  await addProject(running, project);
  await page.getByRole('tab', { name: 'Instruções' }).click();
  const editor = page.getByRole('textbox', { name: 'Conteúdo de CLAUDE.md' });

  await editor.fill('# Regras\nalterado\n');
  await page.getByRole('button', { name: 'Revisar alterações' }).click();
  await expect(page.getByText('original')).toBeVisible();
  await page.getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByText(/^Salvo/)).toBeVisible();
  expect(readFileSync(file, 'utf8')).toBe('# Regras\r\nalterado\r\n');

  await editor.fill('# Regras\nminha versão\n');
  writeFileSync(file, '# Regras\r\nde fora\r\n');
  await page.getByRole('button', { name: 'Revisar alterações' }).click();
  await page.getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByText(/mudou no disco/)).toBeVisible();
  await expect(page.getByText('de fora')).toBeVisible();
  expect(readFileSync(file, 'utf8')).toContain('de fora');
  await page.getByRole('button', { name: 'Salvar' }).click();
  await expect(page.getByText(/^Salvo/)).toBeVisible();
  expect(readFileSync(file, 'utf8')).toContain('minha versão');

  await page.getByRole('button', { name: 'Histórico' }).click();
  await expect(page.getByRole('list', { name: 'Versões' }).getByRole('listitem')).toHaveCount(2);
  await page.getByRole('button', { name: 'Restaurar esta versão' }).click();
  await expect(editor).toHaveValue('# Regras\nde fora\n');
  expect(readFileSync(file, 'utf8')).toBe('# Regras\r\nde fora\r\n');

  // Fechar com texto não salvo pergunta antes.
  await editor.fill('não salvo');
  const close = () =>
    app.evaluate(({ BrowserWindow, dialog }, answer) => {
      const shown: string[] = [];
      dialog.showMessageBoxSync = ((_window: unknown, options: { message: string }) => {
        shown.push(options.message);
        return answer;
      }) as unknown as typeof dialog.showMessageBoxSync;
      BrowserWindow.getAllWindows()[0]?.close();
      return new Promise<string[]>((resolve) => setTimeout(() => resolve(shown), 500));
    }, 0);
  expect(await close()).toEqual(['Há alterações não salvas em um arquivo de instruções.']);
  await expect(editor).toHaveValue('não salvo');
  await page.getByRole('button', { name: 'Descartar' }).click();
});
