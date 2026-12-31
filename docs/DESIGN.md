---
name: AI Workspace
description: Ferramenta de trabalho densa e calma, em três colunas, neutra com destaque âmbar
colors:
  background: '#fbfbfa'
  rail: '#f1f1ef'
  foreground: '#21211f'
  muted-foreground: '#62625d'
  border: '#dededa'
  primary: '#8a4b08'
  primary-hover: '#743e05'
  primary-foreground: '#ffffff'
  selected: '#f3e9db'
  hover: '#f3f3f1'
  destructive: '#a8281e'
  added: '#1d6637'
  added-surface: '#e4f1e7'
  removed-surface: '#f9e8e6'
  dark-background: '#1b1b1a'
  dark-rail: '#151514'
  dark-foreground: '#e9e8e4'
  dark-muted-foreground: '#a3a29b'
  dark-border: '#353532'
  dark-primary: '#e2a55b'
  dark-primary-hover: '#edb775'
  dark-primary-foreground: '#241603'
  dark-selected: '#37301f'
  dark-hover: '#252523'
  dark-destructive: '#f0958a'
  dark-added: '#8ccf9f'
  dark-added-surface: '#1d3023'
  dark-removed-surface: '#3a2321'
typography:
  body:
    fontFamily: 'Hanken Grotesk Variable, Segoe UI, sans-serif'
    fontSize: '0.875rem'
    fontWeight: 400
    lineHeight: 1.45
  title:
    fontFamily: 'Hanken Grotesk Variable, Segoe UI, sans-serif'
    fontSize: '1rem'
    fontWeight: 600
  label:
    fontFamily: 'Hanken Grotesk Variable, Segoe UI, sans-serif'
    fontSize: '0.8125rem'
    fontWeight: 500
  path:
    fontFamily: 'JetBrains Mono Variable, Consolas, monospace'
    fontSize: '0.75rem'
    fontWeight: 400
rounded:
  sm: '4px'
  md: '5px'
components:
  button-primary:
    backgroundColor: '{colors.primary}'
    textColor: '{colors.primary-foreground}'
    rounded: '{rounded.md}'
    height: '30px'
  button-primary-hover:
    backgroundColor: '{colors.primary-hover}'
---

# Design

Fonte dos tokens: `frontend/src/styles/index.css`. Direção escolhida pelo autor em 31/12/2026: três colunas, com destaque âmbar.

## Overview

Usado no computador de trabalho, ao lado da IDE e do terminal, em consultas rápidas. A interface deve sumir na tarefa: padrões conhecidos, densidade de ferramenta e nada decorativo.

**Marca própria:** a barra de caminho. Ela mostra o caminho real do disco e destaca em âmbar o trecho a partir do qual o aplicativo tem permissão. O mesmo princípio, mostrar de onde vem e até onde vale, deve guiar as telas de escopo e precedência.

## Colors

Neutros levemente quentes e um só destaque. Âmbar aparece em ação principal, seleção, pastas e área autorizada; nunca como decoração. Vermelho para erro, ação destrutiva e linha removida; verde só para linha adicionada em uma comparação, sempre com os sinais `+` e `−`. O tema segue o sistema. Contraste mínimo de 4,5:1 para texto, verificado com axe nos dois temas.

## Typography

Hanken Grotesk em toda a interface. JetBrains Mono só para caminhos, código e identificadores. Títulos de 16 px se distinguem do corpo de 14 px pelo peso: a escala curta é intencional. Piso de 12 px. Números em colunas usam algarismos tabulares.

## Layout

Navegação de 196 px, lista de 264 px e conteúdo flexível; abaixo de 1000 px, 164 e 216. Janela mínima de 820 × 520, em que o nome de um item ocupa a linha inteira e escopo e estado descem. Cabeçalhos de 52 px alinhados entre colunas, linhas de 33 px. Divisões por linha de 1 px, nunca por cartões.

## Elevation & Depth

Sem sombras. A navegação usa um tom mais fechado que o conteúdo.

## Shapes

Raio de 4 a 5 px em controles; listas e painéis com cantos retos.

## Components

- **Botão:** um principal por área; os demais são secundários, com borda.
- **Lista:** a linha inteira é clicável e a selecionada recebe fundo e `aria-current`.
- **Painel que substitui outro:** `FocusedHeading` recebe o foco; ao voltar, o foco retorna ao item de origem.
- **Revisão de alterações:** `ChangeReview` é a última parada antes do disco, igual para todos os recursos. Mudança que amplia permissões exige um aceite próprio.
- **Vazio:** diz o que é a área e como começar.
- **Dado de fora:** listas do GitHub mostram quantas consultas restam e abrem no navegador; situação em palavras, vermelho só para o que falhou.
- **Espera:** texto que só aparece após 400 ms. **Erro:** o que houve e o que fazer, no lugar do conteúdo.
- **Ícones:** Lucide, 16 px, traço 1,75, sempre ligados a tipo ou ação.
- **Movimento:** transições de cor; nada além disso sem motivo funcional.

## Do's and Don'ts

- Mostre caminhos longos pelo final, que é o que diferencia.
- Mova o foco do teclado quando o item acionado sair da tela.
- Não use gradientes, vidro, sombras, cartões aninhados, badges sem função ou textos promocionais.
- Não mostre seções que ainda não funcionam.
