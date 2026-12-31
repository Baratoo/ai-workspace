# Roadmap e backlog

Sem datas: cada versão começa quando a anterior estiver em uso.

| Versão | Tema | Conteúdo |
|---|---|---|
| 0.0 | Fundação | Concluída |
| 0.1 | MVP | Concluído, ver [MVP.md](MVP.md) |
| 0.2 | Skills | Concluído: gestão completa, atualizações, fontes, biblioteca, Git e linha do tempo |
| 0.3 | Demais recursos | Concluído: subagents, hooks, MCP, permissões e conflitos |
| 0.4 | Reuso | Concluído: templates de ambiente com prévia, exportação e comparação entre projetos |
| 0.5 | GitHub | Concluído: conta por código, PRs, issues, commits, branches, releases e Actions, somente consulta |
| 1.0 | Distribuição | Assinatura digital, atualização automática e site |

## Backlog técnico

- Políticas da organização no registro do Windows, plugins e Skills da conta claude.ai no inventário.
- Skills e subagents de pastas acima do projeto, até a raiz do repositório.
- Importar Skills que também são plugins, mostrando hooks e MCP.
- Usar os certificados do Windows na importação, para redes com inspeção de HTTPS.
- Reavaliar TypeScript 7 quando o `typescript-eslint` o suportar.
- Remover os `overrides` do empacotador quando o `electron-builder` 27 for estável.
- Medir cache AOT da JVM se a abertura incomodar.
- Linux e macOS: runtime e empacotamento próprios; o código já evita dependências do Windows fora do resolvedor de caminhos.
- Definir a licença antes de publicar (sugestão: MIT).

## Em avaliação

Operações de escrita no Git (commit, push, branches) e gestão de Pull Requests.
