import type { GitHubEntryState } from '@/lib/api';

export const stateLabels: Record<GitHubEntryState, string> = {
  OPEN: 'aberto',
  DRAFT: 'rascunho',
  MERGED: 'integrado',
  CLOSED: 'fechado',
  PRERELEASE: 'pré-lançamento',
  PUBLISHED: 'publicada',
  PROTECTED: 'protegida',
  PENDING: 'em andamento',
  SUCCESS: 'aprovado',
  FAILURE: 'falhou',
  CANCELLED: 'cancelado',
  SKIPPED: 'não executado',
  ACTION_REQUIRED: 'pede uma ação',
};
