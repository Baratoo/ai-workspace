import type { ReactNode } from 'react';

const focus = (heading: HTMLHeadingElement | null) => heading?.focus();

/**
 * Título de um painel que substitui outro. Recebe o foco ao aparecer: o botão acionado sumiu da
 * tela, e sem isto quem usa teclado ou leitor de tela voltaria ao início da janela.
 */
export function FocusedHeading({ children }: { children: ReactNode }) {
  return (
    <h3 ref={focus} tabIndex={-1} className="mr-auto truncate font-medium outline-none">
      {children}
    </h3>
  );
}
