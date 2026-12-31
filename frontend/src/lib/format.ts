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

const dateTime = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });

export const formatDateTime = (iso: string) => dateTime.format(new Date(iso));

const dateOnly = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short' });

export const formatDate = (iso: string) => dateOnly.format(new Date(iso));

const day = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'full' });
const time = new Intl.DateTimeFormat('pt-BR', { timeStyle: 'short' });

export const formatDay = (iso: string) => day.format(new Date(iso));
export const formatTime = (iso: string) => time.format(new Date(iso));
