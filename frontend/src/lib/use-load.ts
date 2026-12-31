import { useEffect, useState } from 'react';

export type Load<T> =
  { status: 'loading' } | { status: 'ready'; data: T } | { status: 'error'; message: string };

/**
 * Carrega dados sempre que `key` muda. Respostas de uma chave anterior são descartadas, para que
 * uma pasta lenta nunca apareça no lugar da que está selecionada.
 */
export function useLoad<T>(key: string, load: () => Promise<T>): Load<T> {
  const [result, setResult] = useState<{ key: string; load: Load<T> }>();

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
  }, [key]);

  return result?.key === key ? result.load : { status: 'loading' };
}
