# AI Workspace

Aplicativo desktop para ver, organizar e reaproveitar os ambientes do Claude Code dos seus projetos. Tudo roda no seu computador.

> **Situação:** MVP, versão 0.1.0. O que vem a seguir está em [docs/ROADMAP.md](docs/ROADMAP.md).

## O que faz

- **Projetos:** adiciona um a um ou encontra os que estão dentro de uma pasta; abre no Explorador, PowerShell, VS Code ou IntelliJ.
- **Configurações:** mostra instruções, ajustes, hooks, Skills, subagents e MCP, de onde vêm e o que está em vigor.
- **CLAUDE.md:** edita com revisão das diferenças, aviso de mudança externa e histórico para restaurar.
- **Skills:** lista e inspeciona as instaladas; importa do GitHub em commit fixado, depois de mostrar os arquivos.
- **Git:** branch e alterações pendentes, só leitura.

Nada é gravado sem confirmação, e nada que venha de terceiros é executado pelo aplicativo.

## Como funciona

Uma janela Electron exibe a interface React e inicia um serviço Spring Boot local, que guarda dados em SQLite. O instalador já inclui o Java. Detalhes em [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) e [docs/SECURITY.md](docs/SECURITY.md).

## Desenvolvimento

Requisitos: Windows 10 ou 11, Git, Node.js 24 e pnpm 12. O JDK 25 é instalado dentro do projeto e não interfere em outros Javas.

```powershell
pnpm install
pnpm run setup:jdk   # baixa o Temurin 25 para .tools/
pnpm dev
```

## Testes

```powershell
pnpm lint; pnpm typecheck; pnpm format:check
pnpm test            # interface e protocolo desktop
pnpm test:backend    # API, SQLite e segurança de arquivos
pnpm build; pnpm test:e2e   # aplicativo real no Electron
```

## Gerar o instalador

```powershell
pnpm build
pnpm package          # desktop/release/AI-Workspace-Setup-<versão>.exe
pnpm verify:package   # instala, executa sem Java nem Node e desinstala
```

O instalador ainda não é assinado; o Windows pode exibir um aviso do SmartScreen.

## Documentação

Comece por [docs/PRODUCT.md](docs/PRODUCT.md) e [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md). A situação atual está em [docs/PROGRESS.md](docs/PROGRESS.md).
