import type { Project } from '@/lib/desktop';

/** "Claude Code, Git, Delphi" */
export function describeMarkers({ claude, git, technologies }: Project['markers']): string {
  return [...(claude ? ['Claude Code'] : []), ...(git ? ['Git'] : []), ...technologies].join(', ');
}
