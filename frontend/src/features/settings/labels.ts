import type { InventoryItem, Scope } from '@/lib/api';

export const scopeLabels: Record<Scope, string> = {
  MANAGED: 'Organização',
  LOCAL: 'Projeto (local)',
  PROJECT: 'Projeto',
  USER: 'Pessoal',
};

export const statusLabels: Record<InventoryItem['status'], string> = {
  ACTIVE: 'Em vigor',
  COMBINED: 'Somado',
  OVERRIDDEN: 'Substituído',
  IGNORED: 'Não se aplica',
  UNVERIFIED: 'Não verificado',
};
