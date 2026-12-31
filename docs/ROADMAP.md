# Roadmap e backlog

Sem datas: cada versão começa quando a anterior estiver em uso.

| Versão | Tema | Conteúdo |
|---|---|---|
| 0.0 | Fundação | Concluída |
| 0.1 | MVP | Concluído, ver [MVP.md](MVP.md) |
| 0.2 | Evolução das Skills | Atualizações com diff e aprovação, reversão, catálogo de fontes, histórico Git e linha do tempo do ambiente de IA |
| 0.3 | Demais recursos | Subagents, hooks, MCP, permissões e conflitos |
| 0.4 | Reuso | Templates de ambiente com prévia, comparação entre projetos, exportação de Skills |
| 0.5 | GitHub | Conta vinculada, PRs, issues, releases e Actions, somente consulta |
| 1.0 | Distribuição | Assinatura digital, atualização automática e site |

## Backlog técnico

- Políticas da organização no registro do Windows, plugins e Skills da conta claude.ai no inventário.
- Skills e subagents de pastas acima do projeto, até a raiz do repositório.
- Importar Skills que também são plugins, mostrando hooks e MCP.
- Usar os certificados do Windows na importação, para redes com inspeção de HTTPS.
- Escolha manual de tema.
- Reavaliar TypeScript 7 quando o `typescript-eslint` o suportar.
- Reavaliar `electron-builder` para eliminar as dependências vulneráveis de build.
- Medir cache AOT da JVM se a abertura incomodar.
- Linux e macOS: runtime e empacotamento próprios; o código já evita dependências do Windows fora do resolvedor de caminhos.
- Definir a licença antes de publicar (sugestão: MIT).

## Em avaliação

Operações de escrita no Git (commit, push, branches) e gestão de Pull Requests.
