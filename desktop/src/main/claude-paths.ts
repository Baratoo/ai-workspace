import { join } from 'node:path';

export interface ClaudePaths {
  home: string;
  userConfig: string;
  managed: string;
}

/** Locais oficiais; CLAUDE_CONFIG_DIR muda a pasta pessoal, inclusive a de .claude.json. */
export function claudePaths(
  environment: Record<string, string | undefined>,
  userHome: string,
): ClaudePaths {
  const custom = environment['CLAUDE_CONFIG_DIR'];
  return {
    home: custom || join(userHome, '.claude'),
    userConfig: join(custom || userHome, '.claude.json'),
    managed: join(environment['ProgramFiles'] ?? 'C:/Program Files', 'ClaudeCode'),
  };
}
