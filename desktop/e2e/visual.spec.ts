import AxeBuilder from '@axe-core/playwright';
import { expect } from '@playwright/test';
import { spawnSync } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { answerPicker, desktopDirectory, openSection, test } from './app';

for (const colorScheme of ['light', 'dark'] as const) {
  test(`tema ${colorScheme}: sem violações de acessibilidade`, async ({ running, temp }) => {
    const { app, page } = running;
    const capture = (name: string) =>
      page.screenshot({
        path: join(desktopDirectory, `test-results/visual/${name}-${colorScheme}.png`),
      });
    const audit = async () =>
      (await new AxeBuilder({ page }).setLegacyMode().analyze()).violations.map(
        ({ id, nodes }) => `${id}: ${nodes.map((node) => node.html).join(' | ')}`,
      );

    await page.emulateMedia({ colorScheme });
    await expect(page.getByText('Nenhum projeto ainda')).toBeVisible({ timeout: 30_000 });
    expect(await audit()).toEqual([]);
    await capture('vazio');

    const project = join(temp, 'erp-integracoes');
    for (const name of ['.claude', 'backend', 'docs']) {
      mkdirSync(join(project, name), { recursive: true });
    }
    writeFileSync(join(project, 'CLAUDE.md'), '# ERP\n\n- Rode os testes.\n'.repeat(2));
    writeFileSync(join(project, 'README.md'), 'x'.repeat(900));
    writeFileSync(join(project, 'ERP.dproj'), '');
    writeFileSync(
      join(project, '.claude/settings.json'),
      JSON.stringify({
        model: 'sonnet',
        env: { API_TOKEN: 'segredo-visual' },
        permissions: { allow: ['Bash(pnpm test)', 'Bash(pnpm lint)', 'Read', 'Edit'] },
        hooks: { Stop: [{ hooks: [{ type: 'command', command: 'node aviso.mjs' }] }] },
      }),
    );
    const personal = join(temp, 'perfil/claude');
    mkdirSync(join(personal, 'skills/deploy'), { recursive: true });
    writeFileSync(join(personal, 'settings.json'), '{"model":"opus"}');
    writeFileSync(
      join(personal, 'skills/deploy/SKILL.md'),
      '---\ndescription: Publica o sistema\nallowed-tools: Bash(git push *)\n---\n# Publicar\n',
    );
    mkdirSync(join(temp, 'portal'));
    const git = (...args: string[]) => {
      const identity = ['-c', 'user.name=Ana', '-c', 'user.email=ana@example.com'];
      const result = spawnSync('git', ['-C', join(temp, 'portal'), ...identity, ...args]);
      expect(result.status, String(result.stderr)).toBe(0);
    };
    git('init', '-b', 'main');
    writeFileSync(join(temp, 'portal/CLAUDE.md'), '# Portal\n');
    git('add', '.');
    git('commit', '-m', 'Regras do portal');
    writeFileSync(join(temp, 'portal/novo.txt'), 'x');
    await answerPicker(app, temp);
    await page.getByRole('button', { name: 'Adicionar' }).click();
    await page.getByRole('button', { name: /vários projetos/ }).click();
    await expect(page.getByRole('checkbox', { name: /portal/ })).toBeChecked();
    expect(await audit()).toEqual([]);
    await capture('descoberta');
    await page.getByRole('button', { name: 'Adicionar 2 projetos' }).click();
    await expect(page.getByRole('heading', { name: 'erp-integracoes' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'PowerShell' })).toBeVisible();
    await expect(page.getByText('main, 1 pendência')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('projeto');

    await openSection(page, 'Resumo');
    await expect(page.getByText(/pode ser diferente/)).toBeVisible();
    await app.evaluate(({ dialog }) => {
      dialog.showMessageBox = async () => ({ response: 0, checkboxChecked: false });
    });
    await page.getByRole('button', { name: 'Incluir…' }).click();
    await expect(page.getByText('Substituído por: projeto')).toBeVisible();
    await expect(page.getByText('segredo-visual')).toHaveCount(0);
    await page.mouse.move(0, 0);
    expect(await audit()).toEqual([]);
    await capture('configuracoes');

    await openSection(page, 'Instruções');
    const editor = page.getByRole('textbox', { name: 'Conteúdo de CLAUDE.md' });
    await editor.fill('# ERP\n\n- Testes antes de concluir.\n');
    expect(await audit()).toEqual([]);
    await capture('instrucoes');
    await page.getByRole('button', { name: 'Revisar alterações' }).click();
    await expect(page.getByText('- Testes antes de concluir.')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('revisao');
    await page.getByRole('button', { name: 'Voltar', exact: true }).click();
    await page.getByRole('button', { name: 'Descartar' }).click();

    await openSection(page, 'Skills');
    await expect(page.getByRole('button', { name: /deploy/ })).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('skills');
    await page.getByRole('button', { name: /deploy/ }).click();
    await expect(page.getByText('Ferramentas liberadas sem pedir confirmação')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('skill');
    await page.getByRole('button', { name: 'Copiar para…' }).click();
    expect(await audit()).toEqual([]);
    await page.getByRole('button', { name: 'Cancelar' }).click();

    writeFileSync(
      join(project, '.mcp.json'),
      JSON.stringify({
        mcpServers: { banco: { command: 'nao-existe', args: ['--porta', '1'], env: { S: 'x' } } },
      }),
    );
    await openSection(page, 'Hooks');
    await expect(page.getByText('node aviso.mjs')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('hooks');
    await page.getByRole('button', { name: 'Editar' }).click();
    expect(await audit()).toEqual([]);
    await capture('hook');
    await openSection(page, 'MCP');
    await expect(page.getByText(/nao-existe não foi encontrado/)).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('mcp');
    await page.getByRole('button', { name: 'Adicionar servidor' }).click();
    expect(await audit()).toEqual([]);
    await capture('mcp-novo');
    await openSection(page, 'Ajustes e permissões');
    await expect(page.getByText('Bash(pnpm lint)')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('permissoes');
    await page.getByRole('button', { name: 'Novo ajuste' }).click();
    await page.getByLabel('Chave').fill('cleanupPeriodDays');
    expect(await audit()).toEqual([]);

    await page.getByRole('tab', { name: 'Arquivos' }).click();
    await expect(page.getByText('CLAUDE.md')).toBeVisible();
    await page.mouse.move(0, 0);
    expect(await audit()).toEqual([]);
    await capture('arquivos');

    await page.getByRole('button', { name: 'Pastas' }).click();
    await expect(page.getByText('Projetos desta pasta')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('pastas');

    await page.getByRole('button', { name: 'Linha do tempo' }).click();
    await expect(page.getByRole('combobox', { name: 'Período' })).toBeVisible();
    await expect(page.getByText('Regras do portal')).toBeVisible({ timeout: 15_000 });
    expect(await audit()).toEqual([]);
    await capture('linha-do-tempo');

    await page.getByRole('button', { name: 'Biblioteca' }).click();
    await expect(page.getByRole('heading', { name: /Pessoal/ })).toBeVisible();
    await expect(page.getByText('Ferramentas liberadas sem pedir confirmação')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('biblioteca');
    await page.getByLabel('Tipo de recurso').selectOption('Templates');
    await expect(page.getByRole('heading', { name: 'Sem templates' })).toBeVisible();
    expect(await audit()).toEqual([]);
    await page.getByRole('button', { name: 'Novo', exact: true }).click();
    await page.getByLabel('Nome').fill('Base Delphi');
    await page.getByLabel('Copiar de').selectOption({ index: 1 });
    await expect(page.getByRole('region', { name: 'Servidores MCP' })).toBeVisible();
    await page.mouse.move(0, 0);
    expect(await audit()).toEqual([]);
    await capture('template-novo');
    await page.getByRole('button', { name: 'Criar', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Base Delphi' })).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('template');
    await page.getByRole('button', { name: 'Aplicar', exact: true }).click();
    await page.getByLabel('Projeto', { exact: true }).selectOption({ index: 1 });
    await expect(page.getByText(/a acrescentar/)).toBeVisible();
    expect(await audit()).toEqual([]);
    await page.getByLabel('Projeto', { exact: true }).selectOption({ index: 2 });
    await expect(page.getByRole('checkbox', { name: 'banco' })).toBeChecked();
    expect(await audit()).toEqual([]);
    await capture('template-aplicar');
    await page.getByRole('button', { name: 'Revisar alterações' }).click();
    await expect(page.getByRole('button', { name: 'Confirmar' })).toBeVisible();
    expect(await audit()).toEqual([]);

    await page.getByRole('button', { name: 'Ajustes' }).click();
    await expect(page.getByText('SQLite')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('ajustes');
  });
}
