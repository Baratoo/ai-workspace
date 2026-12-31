# Produto

<!-- impeccable:product-schema 1 -->

## Platform

web

A interface roda em Electron, em uma janela própria no Windows. Não é um site.

## Users

Desenvolvedores que usam o Claude Code em vários projetos. O primeiro usuário é o próprio autor, que trabalha com Delphi, ERPs, bancos e APIs e está aprendendo Java, Spring Boot e React.

Situação típica: no computador de trabalho, com a IDE e o terminal abertos ao lado, querendo saber em poucos segundos o que está configurado em um projeto e de onde vem cada configuração.

## Problem

As configurações do Claude Code ficam espalhadas entre a pasta do usuário e cada projeto, com escopos e precedências diferentes. É difícil saber o que está em vigor, reaproveitar o que funciona e confiar em Skills de terceiros.

## Purpose

Um lugar local para ver, editar com segurança e reaproveitar o ambiente do Claude Code de todos os projetos. O Claude Code continua funcionando normalmente sem o aplicativo.

## Positioning

- Mostra o que está em vigor em cada projeto e de qual escopo vem.
- Toda Skill de terceiros é inspecionada antes de instalar: scripts, hooks e permissões, com commit fixado.
- Futuro: relaciona a evolução do projeto com a do seu ambiente de IA, usando o Git.

## Capabilities

| Área | Situação |
|---|---|
| Autorizar pastas e listar seu conteúdo | Fundação (Fase 0) |
| Projetos, configurações, CLAUDE.md, Skills, importação do GitHub | MVP, ver [MVP.md](MVP.md) |
| Subagents, hooks, MCP, permissões, templates, GitHub, linha do tempo | Ver [ROADMAP.md](ROADMAP.md) |

Projetos podem ser adicionados um a um ou por um diretório que contenha vários, identificados automaticamente (planejado para o MVP).

## Constraints

- Local-first: funciona sem internet, exceto integrações externas.
- Nunca executa scripts importados nem amplia permissões sozinho.
- Só acessa pastas que o usuário autorizou.
- Preserva propriedades desconhecidas e detecta mudanças externas antes de gravar.
- Não é uma IA, uma IDE, um editor completo nem um substituto do GitHub Desktop.

## Accessibility

WCAG 2.2 AA, navegação completa por teclado, respeito a `prefers-reduced-motion` e aos temas claro e escuro do sistema.

## Voice

Português do Brasil, direto e factual. Sem frases promocionais. Erros dizem o que houve e o que fazer.

## Brand commitments

Limpo, simples e profissional. Neutros com uma cor de destaque, navegação lateral compacta, densidade de ferramenta profissional. Monoespaçada só para caminhos, código e identificadores. Referências de princípio, não de aparência: Linear, VS Code, GitHub Desktop, Raycast.

Evitar: gradientes, vidro fosco decorativo, sombras fortes, cartões aninhados, cantos muito arredondados, ícones e badges sem função, textos promocionais, espaços vazios sem uso e a aparência padrão do shadcn/ui.
