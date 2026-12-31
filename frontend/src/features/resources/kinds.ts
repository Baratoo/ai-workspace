import type { ResourceKind } from '@/lib/desktop';

export type FieldType =
  | { type: 'text' }
  | { type: 'number' }
  | { type: 'boolean' }
  /** Uma entrada por linha. `separator` divide o valor antigo, quando é um texto só. */
  | { type: 'list'; separator: RegExp }
  | { type: 'select'; options: string[] };

export type FieldSchema = {
  key: string;
  label: string;
  hint?: string;
  required?: boolean;
} & FieldType;

interface KindInfo {
  singular: string;
  plural: string;
  /** "Nova Skill", "Novo subagent" */
  create: string;
  namePlaceholder: string;
  nameHint: string;
  template: (name: string) => string;
  fields: FieldSchema[];
}

/** Espaço ou vírgula separam ferramentas, mas não dentro de parênteses: `Bash(git *) Read`. */
const TOOLS = /[\s,]+(?![^(]*\))/;
const COMMA = /\s*,\s*/;
const efforts = ['low', 'medium', 'high', 'xhigh', 'max'];

/** Campos documentados em code.claude.com/docs (skills, sub-agents, memory). */
export const kinds: Record<ResourceKind, KindInfo> = {
  SKILL: {
    singular: 'Skill',
    plural: 'Skills',
    create: 'Nova Skill',
    namePlaceholder: 'revisar-migracao',
    nameHint: 'Letras, números e hífens. É o que você digita depois da barra.',
    template: (name) =>
      `---\nname: ${name}\ndescription: \n---\n\n# ${name}\n\nDescreva aqui o que o Claude deve fazer, passo a passo.\n`,
    fields: [
      {
        key: 'description',
        label: 'Descrição',
        hint: 'O que faz e quando usar. É por ela que o Claude decide carregar a Skill.',
        type: 'text',
        required: true,
      },
      { key: 'when_to_use', label: 'Quando usar', type: 'text' },
      {
        key: 'argument-hint',
        label: 'Dica de argumentos',
        hint: 'Exemplo: [número-da-issue]',
        type: 'text',
      },
      {
        key: 'allowed-tools',
        label: 'Ferramentas liberadas sem confirmação',
        hint: 'Uma por linha. Exemplo: Bash(git status *)',
        type: 'list',
        separator: TOOLS,
      },
      {
        key: 'disallowed-tools',
        label: 'Ferramentas proibidas',
        hint: 'Uma por linha.',
        type: 'list',
        separator: TOOLS,
      },
      {
        key: 'disable-model-invocation',
        label: 'Só eu posso chamar',
        hint: 'O Claude não carrega a Skill por conta própria.',
        type: 'boolean',
      },
      {
        key: 'paths',
        label: 'Só para estes arquivos',
        hint: 'Um padrão por linha. Exemplo: src/**/*.ts',
        type: 'list',
        separator: COMMA,
      },
      { key: 'model', label: 'Modelo', hint: 'Exemplo: sonnet, opus, inherit', type: 'text' },
      { key: 'effort', label: 'Esforço', type: 'select', options: efforts },
      {
        key: 'context',
        label: 'Contexto',
        hint: 'fork roda a Skill em um subagent.',
        type: 'select',
        options: ['fork'],
      },
      { key: 'agent', label: 'Subagent usado com fork', type: 'text' },
    ],
  },
  AGENT: {
    singular: 'subagent',
    plural: 'Subagents',
    create: 'Novo subagent',
    namePlaceholder: 'revisor-de-sql',
    nameHint: 'Letras, números e hífens.',
    template: (name) => `---\nname: ${name}\ndescription: \n---\n\nVocê é um especialista em…\n`,
    fields: [
      { key: 'name', label: 'Nome', type: 'text', required: true },
      {
        key: 'description',
        label: 'Descrição',
        hint: 'Quando o Claude deve passar uma tarefa para ele.',
        type: 'text',
        required: true,
      },
      {
        key: 'tools',
        label: 'Ferramentas',
        hint: 'Uma por linha. Vazio herda todas as disponíveis.',
        type: 'list',
        separator: TOOLS,
      },
      {
        key: 'disallowedTools',
        label: 'Ferramentas proibidas',
        hint: 'Uma por linha.',
        type: 'list',
        separator: TOOLS,
      },
      { key: 'model', label: 'Modelo', hint: 'Exemplo: sonnet, opus, inherit', type: 'text' },
      { key: 'effort', label: 'Esforço', type: 'select', options: efforts },
      {
        key: 'permissionMode',
        label: 'Modo de permissão',
        type: 'select',
        options: ['default', 'acceptEdits', 'auto', 'dontAsk', 'bypassPermissions', 'plan'],
      },
      {
        key: 'skills',
        label: 'Skills já carregadas',
        hint: 'Uma por linha.',
        type: 'list',
        separator: COMMA,
      },
      { key: 'maxTurns', label: 'Máximo de turnos', type: 'number' },
      {
        key: 'memory',
        label: 'Memória',
        type: 'select',
        options: ['user', 'project', 'local'],
      },
      { key: 'isolation', label: 'Isolamento', type: 'select', options: ['worktree'] },
      { key: 'background', label: 'Sempre em segundo plano', type: 'boolean' },
      {
        key: 'color',
        label: 'Cor',
        type: 'select',
        options: ['red', 'blue', 'green', 'yellow', 'purple', 'orange', 'pink', 'cyan'],
      },
    ],
  },
  RULE: {
    singular: 'rule',
    plural: 'Rules',
    create: 'Nova rule',
    namePlaceholder: 'testes',
    nameHint: 'Um arquivo por assunto. Use barra para uma subpasta.',
    template: (name) => `# ${name}\n\n- \n`,
    fields: [
      {
        key: 'paths',
        label: 'Só para estes arquivos',
        hint: 'Um padrão por linha. Vazio vale sempre. Exemplo: src/**/*.ts',
        type: 'list',
        separator: COMMA,
      },
    ],
  },
  COMMAND: {
    singular: 'comando',
    plural: 'Comandos',
    create: '',
    namePlaceholder: '',
    nameHint: '',
    template: () => '',
    fields: [],
  },
};
