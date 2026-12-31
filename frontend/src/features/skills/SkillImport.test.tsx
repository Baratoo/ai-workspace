import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it, vi } from 'vitest';
import type { SkillPreview } from '@/lib/api';
import { fakeBackend, fakeDesktop, problem } from '@/test-utils';
import { SkillImport } from './SkillImport';

const base = '/api/projects/p1/skill-imports';
let skills: { path: string; name: string }[];
let preview: SkillPreview;
const install = vi.fn();
const installed = vi.fn();

beforeEach(() => {
  fakeDesktop();
  install.mockReset().mockReturnValue({ name: 'deploy' });
  installed.mockReset();
  skills = [{ path: 'skills/deploy', name: 'deploy' }];
  preview = {
    name: 'deploy',
    description: 'Publica',
    files: [{ path: 'SKILL.md', size: 5, readable: true }],
    truncated: false,
    findings: [
      { level: 'ATTENTION', code: 'HOOKS', title: 'Hooks: comandos', items: ['Stop: x.sh'] },
    ],
    fingerprint: 'fp',
    alreadyExists: false,
    personalWins: false,
  };
  fakeBackend({
    [`POST ${base}`]: ({ body }) =>
      (body as { url: string }).url.includes('privado')
        ? problem(404, 'Repositório ou branch não encontrado.')
        : { id: 's1', repository: 'dona/repo', commit: '0123456789abcdef', skills },
    [`POST ${base}/s1/prepare`]: () => preview,
    [`GET ${base}/s1/file`]: () => ({ text: 'texto da skill', problem: null }),
    [`POST ${base}/s1/install`]: ({ body }) => install(body),
  });
});

async function inspect(url = 'https://github.com/dona/repo') {
  render(<SkillImport projectId="p1" onClose={() => undefined} onInstalled={installed} />);
  await userEvent.type(screen.getByRole('textbox', { name: 'Endereço no GitHub' }), url);
  await userEvent.click(screen.getByRole('button', { name: 'Inspecionar' }));
}

it('mostra a inspeção e só instala o que foi mostrado', async () => {
  await inspect();
  expect(await screen.findByText('Stop: x.sh')).toBeVisible();
  expect(await screen.findByText('texto da skill')).toBeVisible();
  expect(install).not.toHaveBeenCalled();
  await userEvent.click(screen.getByRole('button', { name: 'Instalar no projeto' }));
  expect(install).toHaveBeenCalledWith({ fingerprint: 'fp' });
  await expect.poll(() => installed.mock.calls).toEqual([['deploy']]);
});

it('pede para escolher quando há várias Skills', async () => {
  skills = [...skills, { path: 'skills/outra', name: 'outra' }];
  await inspect();
  await userEvent.click(await screen.findByRole('button', { name: /^deploy/ }));
  expect(await screen.findByRole('button', { name: 'Instalar no projeto' })).toBeEnabled();
  await userEvent.click(screen.getByRole('button', { name: 'Voltar' }));
  expect(await screen.findByRole('button', { name: /^outra/ })).toBeVisible();
});

it('não deixa instalar quando está bloqueada ou já existe', async () => {
  preview = {
    ...preview,
    alreadyExists: true,
    findings: [{ level: 'BLOCKING', code: 'PLUGIN', title: 'É também um plugin', items: [] }],
  };
  await inspect();
  expect(await screen.findByText('É também um plugin')).toBeVisible();
  expect(screen.getByText(/já tem uma Skill chamada deploy/)).toBeVisible();
  expect(screen.getByRole('button', { name: 'Instalar no projeto' })).toBeDisabled();
});

it('explica a falha e mantém o endereço digitado', async () => {
  await inspect('https://github.com/dona/privado');
  expect(await screen.findByRole('alert')).toHaveTextContent('Repositório ou branch');
  expect(screen.getByRole('textbox')).toHaveValue('https://github.com/dona/privado');
});
