import { expect } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { addProject, openSection, test } from './app';

test('na janela mínima, só com o teclado, nada é cortado e o foco não se perde', async ({
  running,
  temp,
}) => {
  const { app, page } = running;
  const project = join(temp, 'integracao-de-pedidos-com-nome-muito-comprido');
  const skill = 'skill-com-nome-tambem-muito-comprido';
  mkdirSync(join(project, '.claude/skills', skill), { recursive: true });
  writeFileSync(join(project, '.claude/skills', skill, 'SKILL.md'), 'x'.repeat(400));
  writeFileSync(join(project, 'CLAUDE.md'), 'x'.repeat(400));
  await addProject(running, project);
  await app.evaluate(({ BrowserWindow }) =>
    BrowserWindow.getAllWindows()[0]?.setContentSize(820, 520),
  );

  await page.getByRole('tab', { name: 'Visão geral' }).focus();
  for (const name of ['Claude Code', 'Git', 'Histórico', 'GitHub', 'Arquivos', 'Visão geral']) {
    await page.keyboard.press('ArrowRight');
    await expect(page.getByRole('tab', { name, exact: true })).toBeFocused();
    await expect(page.getByRole('tab', { name, exact: true })).toBeInViewport({ ratio: 1 });
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow).toBeLessThanOrEqual(0);
  }

  for (const section of ['Resumo', 'Instruções', 'Skills']) {
    await openSection(page, section);
    const cut = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(cut).toBeLessThanOrEqual(0);
  }

  await page.getByRole('button', { name: new RegExp(skill) }).press('Enter');
  await expect(page.getByRole('heading', { name: skill })).toBeFocused();
  await page.getByRole('button', { name: 'Voltar', exact: true }).press('Enter');
  await expect(page.getByRole('button', { name: new RegExp(skill) })).toBeFocused();
});
