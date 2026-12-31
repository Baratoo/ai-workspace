import { useEffect, useState } from 'react';
import type { GitHubState } from '@/lib/desktop';

/** Estado da conta do GitHub; indefinido até a primeira resposta. */
export function useGitHub(): GitHubState | undefined {
  const [state, setState] = useState<GitHubState>();
  useEffect(() => {
    let current = true;
    const unsubscribe = window.desktop.onGitHub((next) => {
      current = false; // um aviso é mais recente que a resposta da consulta abaixo
      setState(next);
    });
    void window.desktop.getGitHub().then((initial) => {
      if (current) setState(initial);
    });
    return () => {
      current = false;
      unsubscribe();
    };
  }, []);
  return state;
}

/** Muda quando a conta muda, para as consultas serem refeitas. */
export const accountKey = (state: GitHubState | undefined) =>
  state?.status === 'connected' ? state.login : '';
