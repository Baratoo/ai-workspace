import { expect } from '@playwright/test';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync } from 'node:fs';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { join } from 'node:path';
import { addProject, launch, test } from './app';

const commit = '0123456789abcdef0123456789abcdef01234567';
const files: Record<string, string> = {
  'skills/deploy/SKILL.md':
    '---\ndescription: Publica o sistema\nallowed-tools: Bash(git push *)\n---\n# Publicar\n',
  'skills/deploy/scripts/publicar.ps1': 'New-Item executado.txt\n',
  'skills/outra/SKILL.md': '# Outra\n',
};

/** GitHub falso: mesmas rotas, sem depender da internet nem do limite de consultas. */
async function fakeGitHub(): Promise<{ server: Server; url: string }> {
  const tree = Object.entries(files).map(([path, text]) => ({
    path,
    mode: '100644',
    type: 'blob',
    sha: createHash('sha1')
      .update(`blob ${Buffer.byteLength(text)}\0${text}`)
      .digest('hex'),
    size: Buffer.byteLength(text),
  }));
  const server = createServer((request, response) => {
    const path = new URL(request.url ?? '/', 'http://x').pathname;
    const raw = `/dona/repo/${commit}/`;
    if (path === '/repos/dona/repo/commits/HEAD') response.end(commit);
    else if (path === `/repos/dona/repo/git/trees/${commit}`)
      response.end(JSON.stringify({ tree, truncated: false }));
    else if (path.startsWith(raw) && files[path.slice(raw.length)])
      response.end(files[path.slice(raw.length)]);
    else response.writeHead(404).end();
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  return { server, url: `http://127.0.0.1:${(server.address() as AddressInfo).port}` };
}

test('importa do GitHub com inspeção, remove e restaura', async ({ temp }) => {
  const github = await fakeGitHub();
  const running = await launch(join(temp, 'perfil'), { AIW_GITHUB_URL: github.url });
  const { app, page } = running;
  try {
    const project = join(temp, 'app');
    mkdirSync(project);
    await addProject(running, project);
    const folder = join(project, '.claude/skills/deploy');

    await page.getByRole('tab', { name: 'Skills' }).click();
    await page.getByRole('button', { name: 'Importar do GitHub' }).click();
    await page.getByLabel('Endereço no GitHub').fill('https://github.com/dona/repo');
    await page.getByRole('button', { name: 'Inspecionar' }).click();
    await page.getByRole('button', { name: /^deploy/ }).click();
    await expect(page.getByText('Bash(git push *)', { exact: true })).toBeVisible();
    await page.getByRole('button', { name: /publicar\.ps1/ }).click();
    await expect(page.getByText('New-Item executado.txt')).toBeVisible();
    expect(existsSync(join(project, '.claude'))).toBe(false);

    await page.getByRole('button', { name: 'Instalar no projeto' }).click();
    await expect(page.getByText(/iguais aos do commit/)).toBeVisible();
    expect(readFileSync(join(folder, 'SKILL.md'), 'utf8')).toBe(files['skills/deploy/SKILL.md']);
    expect(existsSync(join(project, 'executado.txt'))).toBe(false);

    await page.getByRole('button', { name: 'Remover do projeto' }).click();
    await page.getByRole('button', { name: 'Remover', exact: true }).click();
    await expect(page.getByText('Removidas pelo aplicativo')).toBeVisible();
    expect(existsSync(folder)).toBe(false);

    await page.getByRole('button', { name: 'Restaurar' }).click();
    await expect(page.getByRole('button', { name: /^deploy/ })).toBeVisible();
    expect(existsSync(join(folder, 'scripts/publicar.ps1'))).toBe(true);

    github.server.close();
    github.server.closeAllConnections();
    await page.getByRole('button', { name: 'Importar do GitHub' }).click();
    await page.getByLabel('Endereço no GitHub').fill('https://github.com/dona/repo');
    await page.getByRole('button', { name: 'Inspecionar' }).click();
    await expect(page.getByRole('alert')).toContainText('Verifique a conexão');
  } finally {
    github.server.close();
    await app.close();
  }
});
