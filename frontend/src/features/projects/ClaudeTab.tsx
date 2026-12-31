import { useNavigation, type ClaudeSection } from '@/app/navigation';
import { HooksView } from '@/features/config/HooksView';
import { McpView } from '@/features/config/McpView';
import { CompareProjects } from '@/features/templates/CompareProjects';
import { SettingsView } from '@/features/config/SettingsView';
import { InstructionsView } from '@/features/instructions/InstructionsView';
import { ProjectResources } from '@/features/resources/ProjectResources';
import { InventoryView } from '@/features/settings/InventoryView';
import { cn } from '@/lib/utils';

const sections: { id: ClaudeSection; label: string }[] = [
  { id: 'summary', label: 'Resumo' },
  { id: 'instructions', label: 'Instruções' },
  { id: 'RULE', label: 'Rules' },
  { id: 'SKILL', label: 'Skills' },
  { id: 'AGENT', label: 'Subagents' },
  { id: 'hooks', label: 'Hooks' },
  { id: 'mcp', label: 'MCP' },
  { id: 'settings', label: 'Ajustes e permissões' },
  { id: 'compare', label: 'Comparar' },
];

/** Tudo que o Claude Code usa no projeto, um assunto por vez. */
export function ClaudeTab({ projectId }: { projectId: string }) {
  const { route, go } = useNavigation();
  const section = (route.view === 'projects' && route.section) || 'summary';
  return (
    <div className="@container flex min-h-0 flex-1">
      <div className="flex min-h-0 min-w-0 flex-1 flex-col @2xl:flex-row">
        <nav
          aria-label="Claude Code"
          className="flex shrink-0 flex-wrap gap-0.5 border-b px-3.5 py-1.5 @2xl:w-[158px] @2xl:flex-col @2xl:border-r @2xl:border-b-0 @2xl:px-2 @2xl:py-2"
        >
          {sections.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              aria-current={section === id ? 'page' : undefined}
              onClick={() => go({ view: 'projects', projectId, tab: 'claude', section: id })}
              className={cn(
                'h-7 rounded-md px-2.5 text-left text-sm whitespace-nowrap transition-colors',
                section === id ? 'bg-selected font-medium' : 'hover:bg-hover',
              )}
            >
              {label}
            </button>
          ))}
        </nav>
        <div className="flex min-h-0 min-w-0 flex-1 flex-col">
          {section === 'summary' && <InventoryView projectId={projectId} />}
          {section === 'instructions' && <InstructionsView projectId={projectId} />}
          {(section === 'SKILL' || section === 'AGENT' || section === 'RULE') && (
            <ProjectResources key={section} projectId={projectId} kind={section} />
          )}
          {section === 'hooks' && <HooksView projectId={projectId} />}
          {section === 'mcp' && <McpView projectId={projectId} />}
          {section === 'settings' && <SettingsView projectId={projectId} />}
          {section === 'compare' && <CompareProjects key={projectId} projectId={projectId} />}
        </div>
      </div>
    </div>
  );
}
