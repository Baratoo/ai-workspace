import { expect } from '@playwright/test';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { findClaude } from '../src/main/claude-command';
import { addProject, openSection, test } from './app';

test('cria subagent, rule, hook, regra e servidor MCP, só depois da revisão', async ({
  running,
  temp,
}) => {
  const { app, page } = running;
  const project = join(temp, 'app');
  mkdirSync(join(project, '.claude'), { recursive: true });
  const settings = join(project, '.claude/settings.json');
  writeFileSync(settings, '{\n  "futuro": { "x": 1 }\n}\n');
  const read = (file: string) =>
    existsSync(join(project, file)) ? readFileSync(join(project, file), 'utf8') : '';
  const click = (name: string | RegExp) =>
    page.getByRole('button', { name, ...(typeof name === 'string' && { exact: true }) }).click();
  await addProject(running, project);

  await openSection(page, 'Subagents');
  await click('Novo subagent');
  await page.getByLabel('Nome').fill('revisor');
  await click('Continuar');
  await page.getByLabel('Descrição (obrigatório)').fill('Revisa SQL');
  await page.getByLabel('Modo de permissão').selectOption('bypassPermissions');
  await click('Revisar alterações');
  // Modo mais permissivo exige o aceite próprio.
  await expect(page.getByRole('button', { name: 'Confirmar' })).toBeDisabled();
  expect(read('.claude/agents/revisor.md')).toBe('');
  await page.getByRole('checkbox', { name: /sem perguntar/ }).check();
  await click('Confirmar');
  await expect.poll(() => read('.claude/agents/revisor.md')).toContain('description: Revisa SQL');

  await openSection(page, 'Rules');
  await click('Nova rule');
  await page.getByLabel('Nome').fill('testes');
  await click('Continuar');
  await page.getByLabel('Só para estes arquivos').fill('src/**/*.ts');
  await click('Revisar alterações');
  await click('Confirmar');
  await expect.poll(() => read('.claude/rules/testes.md')).toContain('src/**/*.ts');

  await openSection(page, 'Hooks');
  await click('Novo hook');
  await page.getByLabel('Onde vale').selectOption('PROJECT');
  await page.getByLabel('Evento').selectOption('SessionStart');
  await page.getByLabel('Comando', { exact: true }).fill('echo x > executado.txt');
  await click('Revisar alterações');
  await expect(page.getByText(/vai rodar sozinho/)).toBeVisible();
  await click('Confirmar');
  await expect.poll(() => read('.claude/settings.json')).toContain('executado.txt');
  expect(read('.claude/settings.json')).toContain('"futuro": { "x": 1 }');
  await expect(page.getByText('echo x > executado.txt')).toBeVisible();

  await openSection(page, 'Ajustes e permissões');
  await click('Nova regra');
  await page.getByLabel('O que fazer').selectOption('deny');
  await page.getByLabel('Regra').fill('Read(.env)');
  await click('Revisar alterações');
  await click('Confirmar');
  await expect.poll(() => read('.claude/settings.local.json')).toContain('Read(.env)');

  await openSection(page, 'MCP');
  await click('Adicionar servidor');
  await page.getByLabel('Começar de um modelo').selectOption('GitHub');
  await page.getByLabel('Cabeçalhos').fill('Authorization=Bearer segredo-direto');
  await click('Revisar alterações');
  await expect(page.getByText(/Não grave credenciais/)).toBeVisible();
  await page.getByLabel('Cabeçalhos').fill('Authorization=Bearer ${AIW_NAO_EXISTE}');
  await click('Revisar alterações');
  await click('Confirmar');
  await expect.poll(() => read('.mcp.json')).toContain('${AIW_NAO_EXISTE}');
  await expect(page.getByText('Variáveis não definidas: AIW_NAO_EXISTE.')).toBeVisible();

  // Nenhum hook foi executado em nenhum momento.
  expect(read('executado.txt')).toBe('');

  // Recusar o diálogo nativo não faz nada.
  await app.evaluate(({ dialog }) => {
    dialog.showMessageBox = async () => ({ response: 1, checkboxChecked: false });
  });
  await click('Testar…');
  await expect(page.getByRole('button', { name: 'Testar…' })).toBeEnabled();
  await expect(page.getByRole('status').filter({ hasText: 'github' })).toHaveCount(0);
});

test('adiciona e remove um servidor pessoal pelo Claude Code instalado', async ({
  running,
  temp,
}) => {
  test.skip(!findClaude(process.env, homedir()), 'O Claude Code não está instalado.');
  const { app, page } = running;
  const project = join(temp, 'com espaço');
  mkdirSync(project);
  const config = join(temp, 'perfil/claude');
  mkdirSync(config, { recursive: true });
  const servers = () => {
    const file = join(config, '.claude.json');
    return existsSync(file)
      ? (JSON.parse(readFileSync(file, 'utf8')) as { mcpServers?: object }).mcpServers
      : undefined;
  };
  await app.evaluate(({ dialog }) => {
    dialog.showMessageBox = async () => ({ response: 0, checkboxChecked: false });
  });
  await addProject(running, project);
  await openSection(page, 'Resumo');
  await page.getByRole('button', { name: 'Incluir…' }).click();
  await openSection(page, 'MCP');
  await page.getByRole('button', { name: 'Adicionar servidor' }).click();
  await page.getByLabel('Nome').fill('exemplo');
  await page.getByLabel('Endereço').fill('https://mcp.example.com/a?b=1&c="d"');
  await page.getByLabel('Onde vale').selectOption('USER');
  await page.getByRole('button', { name: 'Adicionar…' }).click();
  await expect(page.getByText('Servidor adicionado.')).toBeVisible({ timeout: 60_000 });
  expect(servers()).toEqual({
    exemplo: { type: 'http', url: 'https://mcp.example.com/a?b=1&c="d"' },
  });
  await page.getByRole('button', { name: 'Remover…' }).click();
  await expect(page.getByText('Servidor removido.')).toBeVisible({ timeout: 60_000 });
  expect(servers() ?? {}).toEqual({});
});
