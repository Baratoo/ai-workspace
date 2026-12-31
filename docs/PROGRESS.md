# Progresso

Atualizado em 31/12/2026.

## Situação

O plano [plans/0.2-a-0.6.md](plans/0.2-a-0.6.md) foi executado por inteiro. Próximo passo: provar o GitHub com uma conta real e usar o aplicativo no dia a dia antes de decidir a 1.0.

| Entrega | Situação |
|---|---|
| 0.1 MVP | Na `main` (PR #4) |
| 1. 0.2: base de alterações e Skills | Na `main` (PR #5) |
| 2. Git e histórico | Na `main` (PR #6) |
| 3. 0.3: subagents, rules, hooks, MCP e ajustes | Na `main` (PR #7) |
| 4. 0.4: templates | Na `main` (PR #8) |
| 5. 0.5: GitHub | Na `main` (PR #9), menos a prova com uma conta real |
| 6. 0.6: fechamento | Concluída (PR #10) |

## Última verificação (31/12/2026, Windows 10)

| Verificação | Resultado |
|---|---|
| `pnpm test:backend` | 301 testes |
| `pnpm test` | 142 testes |
| `pnpm test:e2e` | 23 testes no Electron real, com axe nos dois temas |
| `pnpm verify:package` | Instalador 0.6.0 aprovado, com atualização desde a 0.5.0, a 0.1.0 e a 0.0.1 |
| `pnpm audit` | Sem vulnerabilidades, inclusive no empacotador |

A revisão de segurança por três agentes independentes apontou 23 problemas. Todos foram corrigidos com teste; o que restou de limite está em [SECURITY.md](SECURITY.md).

## Não verificado

- GitHub com uma conta real: falta o autor cadastrar o GitHub App (o passo a passo está na tela GitHub). Sem conta, as seis listas foram provadas com um repositório público real; com conta, só com um GitHub falso.
- Windows limpo ou Windows 11: o teste do instalador remove Java, Node e Git do ambiente, mas na mesma máquina.
- Leitor de tela: só a verificação automática com axe e a navegação por teclado.
- Políticas reais de uma organização e a configuração pessoal real do autor: testadas só com arquivos simulados.

## Pendências em acompanhamento

- Dois testes de aviso de falha do backend não encontraram o alerta uma vez, na Fase 0. A nova investigação achou e corrigiu uma corrida do mesmo tipo, que só ocorre em desenvolvimento. Não dá para afirmar que era a causa; não se repetiu.
- Uma execução do CI (52997949692) teve 7 falhas em sequência no módulo Git, com o Git deixando de iniciar. A investigação achou um defeito real, já corrigido: o aplicativo podia encerrar processos alheios. É a explicação mais provável, mas a falha não foi reproduzida em 48 repetições no servidor. Os testes agora mostram o erro do Git se voltar.
- Os PRs #2 (TypeScript 7) e #3 (`@types/node` 26) do Dependabot foram recusados por contrariar decisões atuais; a configuração passou a ignorar essas versões principais.
- Push com mais de 1 MB pode falhar com HTTP 401 neste computador. Contorno por comando: `git -c http.postBuffer=33554432 push`.
- Instalador sem assinatura digital.
- Licença do projeto não definida.
