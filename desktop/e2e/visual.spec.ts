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
    await expect(page.getByText('Nenhuma pasta autorizada')).toBeVisible({ timeout: 30_000 });
    expect(await audit()).toEqual([]);
    await capture('vazio');

    const project = join(temp, 'erp-integracoes');
    for (const name of ['.claude', 'backend', 'docs']) {
      mkdirSync(join(project, name), { recursive: true });
    }
    writeFileSync(join(project, 'CLAUDE.md'), 'x'.repeat(4200));
    writeFileSync(join(project, 'README.md'), 'x'.repeat(900));
    await answerPicker(app, project);
    await page.getByRole('button', { name: 'Autorizar' }).click();
    await expect(page.getByText('CLAUDE.md')).toBeVisible();
    await page.mouse.move(0, 0);
    expect(await audit()).toEqual([]);
    await capture('pastas');

    await page.getByRole('button', { name: 'Diagnóstico' }).click();
    await expect(page.getByText('SQLite')).toBeVisible();
    expect(await audit()).toEqual([]);
    await capture('diagnostico');
  });
}
