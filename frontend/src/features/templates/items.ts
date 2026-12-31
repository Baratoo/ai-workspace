import type { EnvironmentItem, EnvironmentKind } from '@/lib/api';

export const groups: { kind: EnvironmentKind; label: string }[] = [
  { kind: 'INSTRUCTIONS', label: 'Instruções' },
  { kind: 'RULE', label: 'Rules' },
  { kind: 'SKILL', label: 'Skills' },
  { kind: 'AGENT', label: 'Subagents' },
  { kind: 'HOOK', label: 'Hooks' },
  { kind: 'PERMISSION', label: 'Permissões' },
  { kind: 'SETTING', label: 'Ajustes' },
  { kind: 'MCP', label: 'Servidores MCP' },
];

const lists: Record<string, string> = { allow: 'Permitir', ask: 'Perguntar', deny: 'Negar' };

/** "Permitir Bash(git *)", "PreToolUse em Bash" */
export function nameOf({ kind, key }: Pick<EnvironmentItem, 'kind' | 'key'>): string {
  const first = key.indexOf(':');
  if (kind === 'PERMISSION' && first > 0) {
    const list = key.slice(0, first);
    return `${lists[list] ?? list} ${key.slice(first + 1)}`;
  }
  if (kind === 'HOOK' && first > 0) {
    // O final é só a impressão digital do conteúdo.
    const matcher = key.slice(first + 1, key.lastIndexOf(':'));
    return key.slice(0, first) + (matcher && ` em ${matcher}`);
  }
  return kind === 'RULE' || kind === 'AGENT' ? key.replace(/\.md$/, '') : key;
}

export const count = (total: number) =>
  total === 0 ? 'Vazio' : total === 1 ? '1 item' : `${total} itens`;
