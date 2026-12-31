import { expect, type Page } from '@playwright/test';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync } from 'node:fs';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { join } from 'node:path';
import { addProject, launch, openSection, test } from './app';

const commit = '0123456789abcdef0123456789abcdef01234567';
const files: Record<string, string> = {
  'skills/deploy/SKILL.md':
    '---\ndescription: Publica o sistema\nallowed-tools: Bash(git push *)\n---\n# Publicar\n',
  'skills/deploy/scripts/publicar.ps1': 'New-Item executado.txt\n',
  'skills/outra/SKILL.md': '# Outra\n',
};

/** GitHub falso: mesmas rotas, sem depender da internet nem do limite de consultas. */
async function fakeGitHub(): Promise<{ server: Server; url: string; publish: () => void }> {
  let head = commit;
  const versions: Record<string, Record<string, string>> = { [commit]: { ...files } };
  const treeOf = (version: Record<string, string>) =>
    Object.entries(version).map(([path, text]) => ({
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
    const tree = /^\/repos\/dona\/repo\/git\/trees\/(\w+)$/.exec(path);
    const raw = /^\/dona\/repo\/(\w+)\/(.+)$/.exec(path);
    const version = versions[(tree ?? raw)?.[1] ?? ''];
    const text = raw && version?.[raw[2]!];
    if (path === '/repos/dona/repo/commits/HEAD') response.end(head);
    else if (tree && version)
      response.end(JSON.stringify({ tree: treeOf(version), truncated: false }));
    else if (text) response.end(text);
    else response.writeHead(404).end();
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  return {
    server,
    url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`,
    publish: () => {
      head = 'f'.repeat(40);
      versions[head] = { ...files, 'skills/deploy/novo.md': 'novidade\n' };
    },
  };
}

const click = (page: Page, name: string | RegExp) =>
  page.getByRole('button', { name, ...(typeof name === 'string' && { exact: true }) }).click();

const consent = (page: Page) => page.getByRole('checkbox', { name: /sem perguntar/ }).check();

test('importa, edita, atualiza, desfaz, copia e remove uma Skill', async ({ temp }) => {
  const github = await fakeGitHub();
  const running = await launch(join(temp, 'perfil'), { AIW_GITHUB_URL: github.url });
  const { app, page } = running;
  try {
    const [project, other] = [join(temp, 'app'), join(temp, 'outro')];
    mkdirSync(project);
    mkdirSync(other);
    await addProject(running, other);
    await addProject(running, project);
    const folder = join(project, '.claude/skills/deploy');
    const skill = () => readFileSync(join(folder, 'SKILL.md'), 'utf8');

    // Importar: nada no disco antes de confirmar, e nenhum script executado.
    await openSection(page, 'Skills');
    await click(page, 'Importar…');
    await page.getByLabel('Endereço no GitHub').fill('https://github.com/dona/repo');
    await click(page, 'Inspecionar');
    await click(page, /^deploy/);
    await expect(page.getByText('Bash(git push *)', { exact: true })).toBeVisible();
    await click(page, /publicar\.ps1/);
    await expect(page.getByText('New-Item executado.txt')).toBeVisible();
    expect(existsSync(join(project, '.claude'))).toBe(false);
    // Libera ferramentas sem perguntar: só instala com o aceite próprio.
    await expect(page.getByRole('button', { name: 'Instalar', exact: true })).toBeDisabled();
    await consent(page);
    await click(page, 'Instalar');
    await expect(page.getByText(/iguais aos do commit/)).toBeVisible();
    expect(skill()).toBe(files['skills/deploy/SKILL.md']);
    expect(existsSync(join(project, 'executado.txt'))).toBe(false);

    // Editar por campo preserva o resto do arquivo.
    await click(page, 'Editar');
    await page.getByLabel('Descrição (obrigatório)').fill('Entrega o sistema');
    await page.getByLabel('Quando usar').click();
    await click(page, 'Revisar alterações');
    await expect(page.getByText('description: Entrega o sistema')).toBeVisible();
    await click(page, 'Confirmar');
    await expect(page.getByRole('button', { name: 'Revisar alterações' })).toBeDisabled();
    expect(skill()).toBe(
      files['skills/deploy/SKILL.md']!.replace('Publica o sistema', 'Entrega o sistema'),
    );
    await click(page, 'Fechar');
    await expect(page.getByText(/alterados depois da instalação/)).toBeVisible();

    // Atualizar avisa sobre a alteração local, e a versão anterior volta.
    github.publish();
    await click(page, 'Procurar atualização');
    await click(page, 'Ver diferenças e atualizar');
    await expect(page.getByText(/Você alterou estes arquivos/)).toBeVisible();
    await click(page, 'Confirmar');
    await expect(page.getByText(/iguais aos do commit/)).toBeVisible();
    expect(existsSync(join(folder, 'novo.md'))).toBe(true);
    await click(page, 'Versões');
    await page.getByRole('button', { name: 'Comparar e restaurar' }).first().click();
    await click(page, 'Confirmar');
    await expect(page.getByRole('heading', { name: 'deploy', exact: true })).toBeVisible();
    expect(existsSync(join(folder, 'novo.md'))).toBe(false);
    expect(skill()).toContain('Entrega o sistema');

    // Copiar para outro projeto e ver as duas cópias na biblioteca.
    await click(page, 'Copiar para…');
    await page.getByRole('combobox', { name: 'Destino' }).selectOption('outro');
    await click(page, 'Revisar cópia');
    await consent(page);
    await click(page, 'Confirmar');
    await expect(page.getByRole('heading', { name: 'deploy', exact: true })).toBeVisible();
    expect(existsSync(join(other, '.claude/skills/deploy/scripts/publicar.ps1'))).toBe(true);

    const zip = join(temp, 'deploy.zip');
    await app.evaluate(({ dialog }, filePath) => {
      dialog.showSaveDialog = async () => ({ canceled: false, filePath });
    }, zip);
    await click(page, 'Exportar…');
    await expect.poll(() => existsSync(zip)).toBe(true);
    expect(readFileSync(zip).subarray(0, 2).toString()).toBe('PK');

    await click(page, 'Remover…');
    await click(page, 'Confirmar');
    await expect(page.getByText('Nada aqui ainda.', { exact: false })).toBeVisible();
    expect(existsSync(folder)).toBe(false);

    await click(page, 'Biblioteca');
    await expect(page.getByRole('heading', { name: 'outro', exact: true })).toBeVisible();

    github.server.close();
    github.server.closeAllConnections();
    await click(page, 'Importar');
    await page.getByLabel('Endereço no GitHub').fill('https://github.com/dona/repo');
    await click(page, 'Inspecionar');
    await expect(page.getByRole('alert')).toContainText('Verifique a conexão');
  } finally {
    github.server.close();
    await app.close();
  }
});

test('lembra o tema escolhido', async ({ temp }) => {
  const userData = join(temp, 'perfil');
  for (const step of ['escolhe', 'reabre']) {
    const { app, page } = await launch(userData);
    await expect(page.getByText('Serviço local ativo')).toBeVisible({ timeout: 30_000 });
    await click(page, 'Ajustes');
    const dark = page.getByRole('radio', { name: 'Escuro' });
    if (step === 'escolhe') await dark.check();
    await expect(dark).toBeChecked();
    expect(await app.evaluate(({ nativeTheme }) => nativeTheme.themeSource)).toBe('dark');
    await app.close();
  }
});
