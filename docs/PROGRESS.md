# Progresso

Atualizado em 31/12/2026.

## Situação

MVP 0.1 concluído na branch `feat/mvp-0.1`, em Pull Request para a `main`: https://github.com/Baratoo/ai-workspace/pull/4. Plano executado: [plans/mvp-0.1.md](plans/mvp-0.1.md).

## Próximo passo

1. O autor revisa e decide o merge do PR #4.
2. Usar a 0.1 no dia a dia e anotar o que incomoda.
3. Planejar a 0.2, conforme o [ROADMAP](ROADMAP.md).

## Última verificação (31/12/2026, Windows 10)

| Verificação | Resultado |
|---|---|
| `pnpm lint`, `typecheck`, `format:check` | Sem problemas |
| `pnpm test:backend` | 170 testes |
| `pnpm test` | 68 testes |
| `pnpm test:e2e` | 17 testes no Electron real, com axe nos dois temas |
| `pnpm verify:package` | Instalar, atualizar da 0.0.1 mantendo dados, abrir sem Java, Node nem Git, usar os módulos, cair, reabrir e desinstalar |
| Importação real do GitHub | `webapp-testing`, de anthropics/skills, reconhecida por uma sessão nova do Claude Code |
| `pnpm dev` | Inicia, com o backend pronto |
| `pnpm audit --prod` | Sem vulnerabilidades |

Instalador: 180 MB. Abertura até a API responder: cerca de 3,5 s.

## Não verificado

- Windows limpo ou Windows 11: o teste do instalador remove Java, Node e Git do ambiente, mas na mesma máquina.
- Leitor de tela: só a verificação automática com axe e a navegação por teclado.
- Políticas reais de uma organização: testadas só com arquivos simulados.
- Inventário com a configuração pessoal real do autor: os testes usam uma falsa.

## Pendências em acompanhamento

- Em uma das primeiras execuções da suíte de ponta a ponta, dois testes de aviso de falha do backend não encontraram o alerta. Não se repetiu em dezenas de execuções e a causa não foi determinada. Se voltar, o `desktop.log` fica anexado ao resultado.
- Uma execução do CI (52997949692) teve 7 falhas em sequência no módulo Git, com o Git deixando de iniciar. A investigação achou um defeito real, já corrigido: o aplicativo podia encerrar processos alheios. É a explicação mais provável, mas a falha não foi reproduzida em 48 repetições no servidor. Os testes agora mostram o erro do Git se voltar.
- `pnpm audit` aponta 36 alertas em `tar`, `minimatch` e `semver`, dependências internas do `electron-builder`. Só rodam ao gerar o instalador. Forçar versões principais novas poderia quebrá-lo; aguardar atualização.
- Os PRs #2 (TypeScript 7) e #3 (`@types/node` 26) do Dependabot foram recusados por contrariar decisões atuais; a configuração passou a ignorar essas versões principais.
- Push com mais de 1 MB pode falhar com HTTP 401 neste computador. Contorno por comando: `git -c http.postBuffer=33554432 push`.
- Instalador sem assinatura digital.
- Licença do projeto não definida.
