/** Texto digitado e a versão do disco em que ele se baseou. */
export interface Draft {
  text: string;
  baseHash: string | null;
}

/**
 * Rascunhos sobrevivem à troca de aba ou de projeto, mas não ao fechamento da janela, que pede
 * confirmação enquanto houver algum.
 */
const drafts = new Map<string, Draft>();

export const getDraft = (key: string) => drafts.get(key);

export function setDraft(key: string, draft: Draft | undefined) {
  if (draft) drafts.set(key, draft);
  else drafts.delete(key);
  window.onbeforeunload = drafts.size > 0 ? (event) => event.preventDefault() : null;
}
