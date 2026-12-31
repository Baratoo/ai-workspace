/** Separa "E:\Projetos\app" em "E:\Projetos\" e "app". Aceita também barras normais. */
export function splitPath(path: string): { parent: string; name: string } {
  const cut = Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1;
  return { parent: path.slice(0, cut), name: path.slice(cut) };
}

/** Encurta pelo início: o fim do caminho é o que diferencia uma pasta da outra. */
export function shortenStart(text: string, max: number): string {
  return text.length <= max ? text : `…${text.slice(1 - max)}`;
}

const units = ['B', 'KB', 'MB', 'GB', 'TB'];
const number = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 1 });

export function formatSize(bytes: number): string {
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${number.format(value)} ${units[unit]}`;
}
