import { expect } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { addProject, test } from './app';

test('mostra o Git e a evolução do ambiente de IA, e desfaz pela linha do tempo', async ({
  running,
  temp,
}) => {
  const { page } = running;
  const project = join(temp, 'app');
  mkdirSync(join(project, '.claude'), { recursive: true });
  const git = (...args: string[]) =>
    execFileSync('git', ['-c', 'user.name=Ana', '-c', 'user.email=a@example.com', ...args], {
      cwd: project,
    });
  const write = (file: string, text: string) => writeFileSync(join(project, file), text);
  const click = (name: string | RegExp) =>
    page.getByRole('button', { name, ...(typeof name === 'string' && { exact: true }) }).click();

  git('init', '-b', 'main');
  write('CLAUDE.md', 'um\n');
  write('.claude/settings.json', '{"model":"opus"}');
  git('add', '.');
  git('commit', '-m', 'primeiro');
  write('.claude/settings.json', '{"model":"sonnet","env":{"T":"segredo-e2e"}}');
  write('codigo.txt', 'x\n');
  git('add', '.');
  git('commit', '-m', 'segundo');
  write('CLAUDE.md', 'dois\n');
  write('novo.txt', 'x\n');

  await addProject(running, project);
  await page.getByRole('tab', { name: 'Git', exact: true }).click();
  await expect(page.getByText('main, sem branch remota acompanhada')).toBeVisible();
  await click(/CLAUDE\.md.*modificado/);
  await expect(page.getByText('dois', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /novo\.txt.*não rastreado/ })).toBeVisible();

  await click('Commits');
  await page.getByRole('checkbox', { name: 'Comparar primeiro' }).check();
  await page.getByRole('checkbox', { name: 'Comparar segundo' }).check();
  await click('Comparar os dois');
  await click(/settings\.json.*modificado/);
  await expect(page.getByText(/sonnet/)).toBeVisible();
  await expect(page.getByText('segredo-e2e')).toHaveCount(0);

  await page.getByRole('tab', { name: 'Histórico' }).click();
  await expect(page.getByText('Ajuste model alterado')).toBeVisible();
  await expect(page.getByText('Ajuste env.T adicionado')).toContainText('valor oculto');

  // Uma mudança feita pelo aplicativo aparece uma vez e pode ser desfeita aqui.
  await page.getByRole('tab', { name: 'Claude Code' }).click();
  await click('Skills');
  await click('Nova Skill');
  await page.getByLabel('Nome').fill('minha');
  await click('Continuar');
  await page.getByLabel('Descrição (obrigatório)').fill('Faz algo');
  await page.getByLabel('Quando usar').click();
  await click('Revisar alterações');
  await click('Confirmar');
  await expect(page.getByRole('heading', { name: 'minha', exact: true })).toBeVisible();
  expect(readFileSync(join(project, '.claude/skills/minha/SKILL.md'), 'utf8')).toContain(
    'Faz algo',
  );

  await click('Linha do tempo');
  await expect(page.getByText('Criar Skill minha')).toHaveCount(1);
  await click('Desfazer…');
  await click('Confirmar');
  await expect(page.getByText('Desfazer: Criar Skill minha')).toBeVisible();
  await expect.poll(() => existsSync(join(project, '.claude/skills/minha/SKILL.md'))).toBe(false);

  await page.getByRole('button', { name: 'Ver commit' }).first().click();
  await expect(page.getByRole('heading', { name: 'segundo' })).toBeVisible();
  await click('Voltar à tela anterior');
  await expect(page.getByRole('heading', { name: 'Linha do tempo' })).toBeVisible();
});
