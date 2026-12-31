import { expect } from '@playwright/test';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { addProject, answerPicker, openSection, test } from './app';

const SECRET = 'segredo-do-template';

test('cria, exporta, importa e aplica um template sem levar segredos', async ({
  running,
  temp,
}) => {
  const { app, page } = running;
  const source = join(temp, 'origem');
  const target = join(temp, 'destino');
  mkdirSync(join(source, '.claude/skills/deploy'), { recursive: true });
  mkdirSync(target);
  writeFileSync(join(source, 'CLAUDE.md'), '# Origem\n');
  writeFileSync(join(target, 'CLAUDE.md'), '# Destino\n');
  writeFileSync(
    join(source, '.claude/skills/deploy/SKILL.md'),
    '---\nname: deploy\ndescription: Publica\n---\nPasso a passo\n',
  );
  writeFileSync(
    join(source, '.claude/settings.json'),
    JSON.stringify({
      env: { CHAVE: SECRET },
      hooks: { Stop: [{ hooks: [{ type: 'command', command: 'echo x > executado.txt' }] }] },
    }),
  );
  writeFileSync(
    join(source, '.mcp.json'),
    JSON.stringify({ mcpServers: { banco: { command: 'npx', env: { SENHA: SECRET } } } }),
  );
  const read = (file: string) =>
    existsSync(join(target, file)) ? readFileSync(join(target, file), 'utf8') : '';
  const click = (name: string) => page.getByRole('button', { name, exact: true }).click();
  await addProject(running, source);
  await addProject(running, target);

  await click('Biblioteca');
  await page.getByLabel('Tipo de recurso').selectOption('Templates');
  await click('Novo');
  await page.getByLabel('Nome').fill('Base');
  await page.getByLabel('Copiar de').selectOption('origem');
  await expect(page.getByRole('checkbox', { name: 'env.CHAVE' })).toBeDisabled();
  await click('Criar');
  await expect(page.getByRole('heading', { name: 'Base' })).toBeVisible();

  const file = join(temp, 'base.json');
  await app.evaluate(({ dialog }, filePath) => {
    dialog.showSaveDialog = async () => ({ canceled: false, filePath });
  }, file);
  await click('Exportar…');
  await expect(page.getByText('Template exportado.')).toBeVisible();
  const exported = readFileSync(file, 'utf8');
  expect(exported).toContain('${SENHA}');
  expect(exported).not.toContain(SECRET);

  // Um arquivo adulterado é recusado; o original entra como outro template.
  const altered = join(temp, 'adulterado.json');
  writeFileSync(altered, exported.replace('"SKILL.md"', '"../../../fora.md"'));
  await answerPicker(app, altered);
  await click('Importar arquivo…');
  await expect(page.getByRole('alert')).toBeVisible();
  await answerPicker(app, file);
  await click('Importar arquivo…');
  await expect(page.getByRole('button', { name: /^Base/ })).toHaveCount(2);

  await click('Aplicar');
  await page.getByLabel('Projeto', { exact: true }).selectOption('destino');
  await expect(page.getByRole('checkbox', { name: 'CLAUDE.md' })).not.toBeChecked();
  await click('Revisar alterações');
  await expect(page.getByText(/Hook que vai rodar sozinho em Stop/)).toBeVisible();
  expect(read('.mcp.json')).toBe('');
  await click('Confirmar');
  await expect.poll(() => read('.mcp.json')).toContain('${SENHA}');
  expect(read('.claude/skills/deploy/SKILL.md')).toContain('Passo a passo');
  expect(read('.claude/settings.json')).not.toContain(SECRET);
  expect(read('CLAUDE.md')).toBe('# Destino\n');
  expect(read('executado.txt')).toBe('');

  // Comparar: só o CLAUDE.md ainda difere, e só muda quando é marcado.
  await click('Projetos');
  await page.getByRole('button', { name: /^destino/ }).click();
  await openSection(page, 'Comparar');
  await page.getByLabel('Comparar com').selectOption('origem');
  await expect(page.getByText(/1 diferente,/)).toBeVisible();
  await page.getByRole('checkbox', { name: 'CLAUDE.md' }).check();
  await click('Revisar alterações');
  await click('Confirmar');
  await expect.poll(() => read('CLAUDE.md')).toBe('# Origem\n');
});
