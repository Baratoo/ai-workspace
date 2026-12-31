import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it } from 'vitest';
import type { InventoryItem } from '@/lib/api';
import { fakeBackend, fakeDesktop } from '@/test-utils';
import { SkillsView } from './SkillsView';

const base = '/api/projects/p1/skills';
const skill = (extra: Partial<InventoryItem>): InventoryItem => ({
  kind: 'SKILL',
  name: 'deploy',
  scope: 'PROJECT',
  file: '.claude/skills/deploy/SKILL.md',
  status: 'ACTIVE',
  values: ['Publica o sistema'],
  note: null,
  ...extra,
});

beforeEach(() => {
  fakeDesktop();
  fakeBackend({
    [`GET ${base}`]: () => ({
      personalIncluded: false,
      problems: [],
      items: [
        skill({ status: 'OVERRIDDEN', note: 'Substituído por: pessoal' }),
        skill({ scope: 'USER' }),
      ],
    }),
    [`GET ${base}/removed`]: () => [],
    [`GET ${base}/details`]: () => ({
      files: [
        { path: 'SKILL.md', size: 10, readable: true },
        { path: 'run.sh', size: 10, readable: true },
        { path: 'atalho', size: null, readable: false },
      ],
      truncated: false,
      findings: [
        { level: 'ATTENTION', code: 'SCRIPTS', title: 'Scripts e programas', items: ['run.sh'] },
      ],
    }),
    [`GET ${base}/file`]: ({ url }) => ({
      text: `<img src=x onerror=alert(1)> de ${url.searchParams.get('path')}`,
      problem: null,
    }),
  });
});

it('mostra nomes sobrepostos e qual deles vale', async () => {
  render(<SkillsView projectId="p1" />);
  const [project, personal] = await screen.findAllByRole('listitem');
  expect(project).toHaveTextContent('Substituído por: pessoal');
  expect(personal).toHaveTextContent('Em vigor');
  expect(screen.getByText(/Mostrando só as Skills do projeto/)).toBeVisible();
});

it('mostra a inspeção e os arquivos sempre como texto', async () => {
  const { container } = render(<SkillsView projectId="p1" />);
  await userEvent.click((await screen.findAllByRole('button', { name: /deploy/ }))[0]!);
  expect(await screen.findByText('Scripts e programas')).toBeVisible();
  expect(await screen.findByText(/<img src=x onerror=alert\(1\)> de SKILL.md/)).toBeVisible();
  expect(container.querySelector('img')).toBeNull();
  expect(screen.getByRole('button', { name: /atalho/ })).toBeDisabled();

  await userEvent.click(screen.getByRole('button', { name: /run\.sh/ }));
  expect(await screen.findByText(/de run\.sh/)).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Voltar' }));
  expect(await screen.findAllByRole('button', { name: /deploy/ })).toHaveLength(2);
});
