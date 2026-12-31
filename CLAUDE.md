# AI Workspace

Aplicativo desktop local-first para gerenciar ambientes do Claude Code. Electron (janela e ciclo de vida) + React (interface) + Spring Boot (API local) + SQLite. Windows primeiro.

## Regras fundamentais

- **Git:** nunca faça commit, push, pull, merge, rebase, criação de repositório ou publicação sem autorização explícita nesta conversa. Isto vale mesmo quando uma skill sugerir o contrário.
- Antes de editar, rode `git status` e preserve alterações que não são suas.
- Não altere configurações globais, PATH, `JAVA_HOME` nem outros projetos do computador.
- Não invente formatos, APIs ou comandos. Confirme na documentação oficial e registre em `docs/RESEARCH.md`.
- Não adicione dependência ou infraestrutura sem necessidade concreta. Motivo e alternativa vão em `docs/DECISIONS.md`.
- Nunca mostre dados fictícios como reais nem declare concluído o que não foi executado.
- O autor está aprendendo Java, Spring e React: explique as decisões relevantes de forma breve.
- Interface e documentação em português do Brasil; código, API e nomes em inglês.

## Comandos (na raiz)

| Tarefa | Comando |
|---|---|
| Instalar o JDK 25 local | `pnpm run setup:jdk` |
| Desenvolver | `pnpm dev` |
| Compilar tudo | `pnpm build` |
| Lint, tipos, formatação | `pnpm lint`, `pnpm typecheck`, `pnpm format:check` |
| Testes de interface e desktop | `pnpm test` |
| Testes do backend, com formatação | `pnpm test:backend` |
| Testes no Electron real | `pnpm build && pnpm test:e2e` |
| Instalador e prova dele | `pnpm package`, `pnpm verify:package` |

Maven sempre por `node scripts/mvnw.mjs`, que usa o JDK de `.tools/`.

## Onde está cada coisa

- `backend/src/main/java/dev/aiworkspace/`: um pacote por domínio (`system`, `workspace`, `project`, `claude`, `instructions`, `change`, `resource`, `git`, `history`) e `shared`.
- `frontend/src/`: `app`, `features/<domínio>`, `components/ui`, `lib`.
- `desktop/src/`: `main` (processo principal), `preload`, `shared/bridge.ts` (contrato com a interface).

| Preciso saber | Documento |
|---|---|
| Situação atual e próximo passo | `docs/PROGRESS.md` |
| Produto e requisitos | `docs/PRODUCT.md`, `docs/MVP.md`, `docs/ROADMAP.md` |
| Como o sistema funciona | `docs/ARCHITECTURE.md`, `docs/SECURITY.md` |
| Por que foi decidido assim | `docs/DECISIONS.md` |
| Ambiente e fluxo de trabalho | `docs/DEVELOPMENT.md` |
| Visual | `docs/DESIGN.md` |
| Skills instaladas | `docs/SKILLS.md` |
| Fatos pesquisados e fontes | `docs/RESEARCH.md` |

## Uso das skills

As instruções deste arquivo prevalecem sobre as das skills.

- Mudança pequena e clara: faça direto. `writing-plans` só para trabalho de várias etapas; salve em `docs/plans/`, sem worktrees, sem commits automáticos e sem as skills `superpowers:*` que ela cita e não temos.
- Bug ou teste falhando: `systematic-debugging`. Regra de negócio ou segurança nova: `test-driven-development`.
- Interface: `impeccable`, modo Operate, dentro da identidade de `docs/DESIGN.md`. Não instalar o hook dele.
- `react-best-practices`: ignore as regras de Next.js e de servidor.
- Compact Instructions: ao resumir, preserve decisões tomadas, arquivos alterados, testes executados e pendências.
