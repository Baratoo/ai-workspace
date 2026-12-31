import { useCallback, useEffect, useState } from 'react';

export type Load<T> =
  { status: 'loading' } | { status: 'ready'; data: T } | { status: 'error'; message: string };

/**
 * Carrega dados sempre que `key` muda e devolve também uma função para reler.
 *
 * Respostas de uma chave anterior são descartadas, para que um projeto lento nunca apareça no
 * lugar do que está selecionado. Ao reler, os dados atuais continuam na tela até os novos chegarem.
 */
export function useLoad<T>(
  key: string,
  load: () => Promise<T>,
  { refreshOnFocus = false } = {},
): [Load<T>, () => void] {
  const [result, setResult] = useState<{ key: string; load: Load<T> }>();
  const [revision, setRevision] = useState(0);
  const reload = useCallback(() => setRevision((current) => current + 1), []);

  useEffect(() => {
    let current = true;
    load().then(
      (data) => current && setResult({ key, load: { status: 'ready', data } }),
      (error: Error) =>
        current && setResult({ key, load: { status: 'error', message: error.message } }),
    );
    return () => {
      current = false;
    };
    // `load` é recriada a cada render; `key` identifica o que ela busca.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, revision]);

  useEffect(() => {
    if (!refreshOnFocus) return;
    window.addEventListener('focus', reload);
    return () => window.removeEventListener('focus', reload);
  }, [refreshOnFocus, reload]);

  return [result?.key === key ? result.load : { status: 'loading' }, reload];
}
