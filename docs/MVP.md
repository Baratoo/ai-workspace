# MVP (versão 0.1)

**Situação:** implementado em 31/12/2026. Verificações em [PROGRESS.md](PROGRESS.md).

**Objetivo:** responder em segundos "o que está configurado neste projeto e de onde vem?" e permitir instalar uma Skill de terceiros com segurança.

## Entregas, na ordem de construção

1. **Projetos.** Duas formas de adicionar:
   - **Projeto individual:** a pasta escolhida é o projeto.
   - **Diretório com vários projetos:** o aplicativo identifica automaticamente os projetos dentro dele.

   Em ambos os casos, detectar repositório Git, tecnologias por arquivos conhecidos e presença de configuração do Claude Code. Abrir no Explorador, terminal ou IDE.
2. **Inventário de configurações.** Listar CLAUDE.md, settings, rules, Skills, agents, hooks e `.mcp.json`, com escopo e precedência. Somente leitura.
3. **CLAUDE.md.** Visualizar e editar com diff antes de salvar, backup, detecção de mudança externa e gravação atômica.
4. **Skills.** Listar instaladas por escopo, ver conteúdo e arquivos auxiliares, apontar nomes sobrepostos.
5. **Importar Skill do GitHub por URL.** Baixar em um commit fixado, mostrar arquivos, scripts, hooks e permissões, escolher projeto e confirmar. Registrar origem, commit e hash. Remover.
6. **Git mínimo.** Branch atual e quantidade de alterações pendentes.

### Como os projetos são identificados

- **Sinais:** arquivos do Claude Code, `.git` ou arquivos de projeto conhecidos (Maven, Gradle, Node, Delphi, .NET, Python, Go, Rust, PHP).
- **Busca:** até três níveis, sem seguir links nem entrar em dependências e saídas de compilação. Ao achar um projeto, não desce mais: um monorepo conta uma vez.
- **Entrada:** só depois de confirmar. Pasta que some continua na lista até ser removida.
- **Duplicidade:** o caminho real é único, seja qual for a forma de adicionar.

Plano detalhado: [plans/mvp-0.1.md](plans/mvp-0.1.md).

## Critérios de aceite

- Funciona sem internet, exceto o item 5.
- Nada é gravado sem confirmação e tudo que é gravado pode ser restaurado.
- Nenhum script importado é executado.
- Configurações gerenciadas pela organização aparecem como somente leitura.

## Fora do MVP

Pesquisa e catálogo de Skills, atualização automática, histórico de commits, edição de hooks, MCP e permissões, templates e conta GitHub.
