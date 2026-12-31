# Progresso

Atualizado em 31/12/2026.

## Situação

Em execução: [plans/0.2-a-0.6.md](plans/0.2-a-0.6.md), uma branch e um PR por entrega.

| Entrega | Situação |
|---|---|
| 0.1 MVP | Na `main` (PR #4) |
| 1. 0.2: base de alterações e Skills | Na `main` (PR #5) |
| 2. Git e histórico | Na `main` (PR #6) |
| 3. 0.3: subagents, rules, hooks, MCP e ajustes | Na `main` (PR #7) |
| 4. 0.4: templates | Na `main` (PR #8) |
| 5. 0.5: GitHub | Concluída, menos a prova com uma conta real |
| 6. 0.6: fechamento | Próxima |

## Última verificação (31/12/2026, Windows 10)

| Verificação | Resultado |
|---|---|
| `pnpm test:backend` | 283 testes |
| `pnpm test` | 135 testes |
| `pnpm test:e2e` | 23 testes no Electron real, com axe nos dois temas |
| `pnpm verify:package` | Aprovado, com atualização da 0.4.0 para a 0.5.0 |
| `pnpm audit` | Sem vulnerabilidades, inclusive no empacotador |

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
