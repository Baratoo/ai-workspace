# Progresso

Atualizado em 31/12/2026.

## Situação

Fase 0 (fundação) concluída localmente. Repositório privado: https://github.com/Baratoo/ai-workspace, branch `main`.

## Próximo passo

1. Confirmar que o CI passa com a correção do download do Electron.
2. Planejar o item 1 do [MVP](MVP.md), projetos, resolvendo as questões listadas nele. A forma de adicionar já está decidida (decisão 16).

## Última verificação (31/12/2026, Windows 10)

| Verificação | Resultado |
|---|---|
| `pnpm lint`, `typecheck`, `format:check` | Sem problemas |
| `pnpm test:backend` | 34 testes |
| `pnpm test` | 36 testes |
| `pnpm test:e2e` | 12 testes no Electron real |
| `pnpm verify:package` | Instalar, abrir sem Java nem Node, cair, reabrir e desinstalar |
| `pnpm dev` | Interface e recarga conectadas |
| `pnpm audit --prod` | Sem vulnerabilidades |
| Skills em sessão nova do Claude Code | 8 externas e 3 próprias |

Instalador: 180 MB; instalado: 396 MB, dos quais 51 MB são o Java. Abertura até a API responder: cerca de 3 a 4 s.

## Não verificado

- CI: a primeira execução falhou em 2 dos 12 testes no Electron, porque testes paralelos disputavam o download dele. Reproduzido e corrigido localmente (`desktop/e2e/global-setup.ts`). As etapas seguintes, auditoria e instalador, ainda não rodaram no GitHub.
- Windows limpo ou Windows 11: o teste do instalador removeu Java e Node do ambiente, mas na mesma máquina.
- Leitor de tela: só a verificação automática com axe.

## Pendências em acompanhamento

- Em uma das primeiras execuções da suíte de ponta a ponta, dois testes de aviso de falha do backend não encontraram o alerta. Não se repetiu em dezenas de execuções e a causa não foi determinada. Se voltar, o `desktop.log` fica anexado ao resultado.
- `pnpm audit` aponta 36 alertas em `tar`, `minimatch` e `semver`, dependências internas do `electron-builder`. Só rodam ao gerar o instalador. Forçar versões principais novas poderia quebrá-lo; aguardar atualização.
- PR #1 do Dependabot (Maven 3.10.3 no wrapper) aguarda análise. Os PRs #2 (TypeScript 7) e #3 (`@types/node` 26) foram recusados por contrariar decisões atuais; a configuração passou a ignorar essas versões principais.
- Push com mais de 1 MB pode falhar com HTTP 401 neste computador. Contorno por comando: `git -c http.postBuffer=33554432 push`.
- Instalador sem assinatura digital.
- Licença do projeto não definida.
