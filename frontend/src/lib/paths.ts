/** Separa "E:\Projetos\app" em "E:\Projetos\" e "app". Aceita também barras normais. */
export function splitPath(path: string): { parent: string; name: string } {
  const cut = Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1;
  return { parent: path.slice(0, cut), name: path.slice(cut) };
}

/** Encurta pelo início: o fim do caminho é o que diferencia uma pasta da outra. */
export function shortenStart(text: string, max: number): string {
  return text.length <= max ? text : `…${text.slice(1 - max)}`;
}
