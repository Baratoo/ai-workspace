import { createContext, use, useCallback, useMemo, useState, type ReactNode } from 'react';
import type { ResourceKind, ResourceRef } from '@/lib/desktop';

export type ProjectTab = 'overview' | 'claude' | 'git' | 'history' | 'github' | 'files';
export type ClaudeSection =
  | 'summary'
  | 'instructions'
  | 'RULE'
  | 'SKILL'
  | 'AGENT'
  | 'hooks'
  | 'mcp'
  | 'settings'
  | 'compare';

/** Onde o usuário está. Cada tela lê daqui, e assim "voltar" funciona em todo o aplicativo. */
export type Route =
  | {
      view: 'projects';
      projectId?: string;
      tab?: ProjectTab;
      section?: ClaudeSection;
      resource?: ResourceRef;
      commit?: string;
    }
  | {
      view: 'library';
      kind?: ResourceKind;
      name?: string;
      panel?: 'sources' | 'templates';
      template?: string;
    }
  | { view: 'timeline' }
  | {
      view: 'github';
      /** `dono/nome`; sem ele, a tela mostra a conta. */
      repository?: string;
    }
  | { view: 'directories' }
  | { view: 'settings' };

interface Navigation {
  route: Route;
  go: (route: Route) => void;
  back: (() => void) | undefined;
}

const NavigationContext = createContext<Navigation | undefined>(undefined);

const HISTORY = 50;

export function NavigationProvider({
  children,
  initial = { view: 'projects' },
}: {
  children: ReactNode;
  initial?: Route;
}) {
  const [stack, setStack] = useState<Route[]>([initial]);
  const go = useCallback(
    (route: Route) => setStack((current) => [...current.slice(1 - HISTORY), route]),
    [],
  );
  const value = useMemo(
    () => ({
      route: stack.at(-1)!,
      go,
      back: stack.length > 1 ? () => setStack((current) => current.slice(0, -1)) : undefined,
    }),
    [stack, go],
  );
  return <NavigationContext value={value}>{children}</NavigationContext>;
}

export function useNavigation(): Navigation {
  const navigation = use(NavigationContext);
  if (!navigation) throw new Error('useNavigation exige NavigationProvider');
  return navigation;
}
