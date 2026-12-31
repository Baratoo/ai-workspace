import type { AiChange, AiChangeKind } from '@/lib/api';

export const kindLabels: Record<AiChangeKind, string> = {
  INSTRUCTIONS: 'Instruções',
  SKILL: 'Skill',
  AGENT: 'Subagent',
  RULE: 'Rule',
  COMMAND: 'Comando',
  HOOK: 'Hook',
  PERMISSION: 'Permissão',
  SETTING: 'Ajuste',
  MCP: 'Servidor MCP',
  OTHER: 'Outro arquivo',
};

const feminine: AiChangeKind[] = ['SKILL', 'RULE', 'PERMISSION'];
const lists: Record<string, string> = {
  allow: 'permitir',
  ask: 'perguntar',
  deny: 'negar',
  additionalDirectories: 'pastas adicionais',
};

/** "Hook adicionado em PreToolUse", "Skill deploy removida" */
export function describeChange({ kind, action, name }: AiChange): string {
  const suffix = feminine.includes(kind) ? 'a' : 'o';
  const verb = { ADDED: 'adicionad', MODIFIED: 'alterad', REMOVED: 'removid' }[action] + suffix;
  if (kind === 'HOOK') return `Hook ${verb} em ${name}`;
  if (kind === 'PERMISSION') return `Permissão ${verb} em ${lists[name] ?? name}`;
  if (kind === 'INSTRUCTIONS') return `${name} ${verb}`;
  return `${kindLabels[kind]} ${name} ${verb}`;
}
