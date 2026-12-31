import AxeBuilder from '@axe-core/playwright';
import { expect } from '@playwright/test';
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { answerPicker, desktopDirectory, test } from './app';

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
    writeFileSync(join(project, 'CLAUDE.md'), 'x'.repeat(4200));
    writeFileSync(join(project, 'README.md'), 'x'.repeat(900));
    writeFileSync(join(project, 'ERP.dproj'), '');
    mkdirSync(join(temp, 'portal/.git'), { recursive: true });
    await answerPicker(app, temp);
    await page.getByRole('button', { name: 'Adicionar' }).click();
    await page.getByRole('button', { name: /vários projetos/ }).click();
    await expect(page.getByRole('checkbox', { name: /portal/ })).toBeChecked();
    expect(await audit()).toEqual([]);
    await capture('descoberta');
    await page.getByRole('button', { name: 'Adicionar 2 projetos' }).click();
    await expect(page.getByRole('heading', { name: 'erp-integracoes' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'PowerShell' })).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('projeto');

    await page.getByRole('tab', { name: 'Arquivos' }).click();
    await expect(page.getByText('CLAUDE.md')).toBeVisible();
    await page.mouse.move(0, 0);
    expect(await audit()).toEqual([]);
    await capture('arquivos');

    await page.getByRole('button', { name: 'Pastas' }).click();
    await expect(page.getByText('Projetos desta pasta')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('pastas');

    await page.getByRole('button', { name: 'Diagnóstico' }).click();
    await expect(page.getByText('SQLite')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('diagnostico');
  });
}
