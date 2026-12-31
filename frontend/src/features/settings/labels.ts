import type { InventoryItem } from '@/lib/api';
import type { Scope } from '@/lib/desktop';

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

/**
 * Linha com nome, escopo e estado. Em pouco espaço o nome fica sozinho em cima, porque é ele que
 * identifica o item. Exige um ancestral com `@container`.
 */
export const scopedRow = {
  row: 'grid grid-cols-[120px_1fr] gap-x-4 px-5 py-2 @lg:grid-cols-[minmax(0,1fr)_120px_110px]',
  name: 'col-span-full truncate font-medium @lg:col-span-1',
};
