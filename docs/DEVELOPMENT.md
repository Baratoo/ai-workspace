# Desenvolvimento

## Ambiente

| Ferramenta | Versão | Observação |
|---|---|---|
| Node.js | 24 | `.nvmrc` |
| pnpm | 12.31.0 | `packageManager` |
| JDK | Temurin 25.0.5.1 | `pnpm run setup:jdk`, em `.tools/`, com SHA-256 conferido |
| Maven | 3.10.3 | Pelo Wrapper; não instale |

Na IDE, aponte o SDK do projeto para `.tools/jdk-25`. Não altere `JAVA_HOME`.

O pnpm não executa scripts de instalação de pacotes (`allowBuilds`). Avalie antes de liberar algum.

## Dia a dia

`pnpm dev` abre o aplicativo com recarga instantânea da interface. Os dados ficam em `AI Workspace Dev`, separados da versão instalada. Mudanças no Java exigem `pnpm build:backend`, e no processo principal do Electron, reiniciar o `pnpm dev`.

Os testes de ponta a ponta usam o resultado de `pnpm build`; compile antes.

## Onde testar

| Mudança | Teste |
|---|---|
| Regra, API, arquivos, banco | `backend`, estendendo `BackendTest` |
| Comportamento de tela | `frontend/src/**/*.test.tsx` |
| Rotas e arquivos do `app://` | `desktop/src/main/app-protocol.test.ts` |
| Integração, processos, segurança, acessibilidade | `desktop/e2e` |
| Instalador | `pnpm verify:package` |

`verify:package` aceita o caminho de um instalador anterior e prova também a atualização.

Os testes nunca leem a sua configuração do Claude Code: o backend não tem caminho padrão para ela, e os testes no Electron usam `CLAUDE_CONFIG_DIR` em pasta temporária. O GitHub é falso (`AIW_GITHUB_URL`).

As capturas dos dois temas ficam em `desktop/test-results/visual`.

## Fluxo

1. `/start-session` para retomar.
2. Branch curta a partir da `main` para mudanças maiores; pequenas podem ir direto.
3. Implementar com testes e rodar as verificações da área.
4. `/finish-session` atualiza os documentos; `/prepare-commit` sugere a mensagem.
5. O commit só acontece com autorização do autor.

Commits seguem [Conventional Commits](https://www.conventionalcommits.org/pt-br/v1.0.0/), em português: `feat(backend): detecta repositórios Git`.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| "O serviço local não iniciou" | Ver `backend.log`; no desenvolvimento, falta `pnpm build:backend` |
| Porta 5173 ocupada no `pnpm dev` | Outro Vite aberto |
| "Unresolved compilation problems" em testes Java | A extensão Java do VS Code gravou em `backend/target` durante a compilação; altere a data do arquivo citado e rode de novo |
| Skill nova não aparece | Abrir nova sessão do Claude Code |
