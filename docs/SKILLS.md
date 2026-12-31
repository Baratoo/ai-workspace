# Skills

Ficam em `.claude/skills/`, no escopo do projeto. As externas foram copiadas sem alteração de um commit fixado, após inspeção de scripts, hooks e permissões, com a licença junto quando o repositório a fornece.

## Externas

| Skill | Origem | Commit | Licença | Finalidade | Hash |
|---|---|---|---|---|---|
| `systematic-debugging` | [obra/superpowers v7.1.0](https://github.com/obra/superpowers) | `522986d` | MIT | Investigar bugs e testes falhando pela causa | `c69f88fb32d19f66` |
| `test-driven-development` | [obra/superpowers v7.1.0](https://github.com/obra/superpowers) | `522986d` | MIT | Regras de negócio e segurança | `254b9b909d8471f1` |
| `verification-before-completion` | [obra/superpowers v7.1.0](https://github.com/obra/superpowers) | `522986d` | MIT | Exigir evidência antes de concluir | `68836616a3b384cb` |
| `writing-plans` | [obra/superpowers v7.1.0](https://github.com/obra/superpowers) | `522986d` | MIT | Planejar trabalho de várias etapas | `e7d11b8f30210a1e` |
| `impeccable` | [pbakaus/impeccable 4.13.22](https://github.com/pbakaus/impeccable) | `98b3a9d` | Apache-2.0 | Definir, revisar e auditar a interface | `335dd0195f99053c` |
| `java-springboot` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `a76e5d4` | MIT | Código Spring Boot 4 | `974edb8b4533cad3` |
| `spring-boot-testing` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `a76e5d4` | MIT | Testes Spring Boot 4 | `c0e89e421f4a99f8` |
| `react-best-practices` | [vercel-labs/agent-skills](https://github.com/vercel-labs/agent-skills) | `18e8440` | MIT (declarada na skill) | Desempenho e padrões React | `8b23771c45bcb670` |

O hash são os 16 primeiros dígitos do SHA-256 dos nomes e conteúdos dos arquivos em ordem, com fim de linha normalizado.

### Impeccable: particularidades

- Instalado sem o hook e sem os agentes, por decisão do autor. Não rode `impeccable install`, que oferece o hook.
- O binário (motor 0.1.57) é baixado na primeira execução e só roda se o SHA-256 conferir com `engine-checksums.txt`.
- Telemetria e busca de atualização desligadas em `.claude/settings.json`. O sorteio de direções visuais ainda consulta impeccable.style; use `IMPECCABLE_OFFLINE=1` para impedir.
- O sorteio de direções grava um arquivo de 33 bytes em `~/.impeccable/seed-salt`, mesmo com `IMPECCABLE_HOME` definido. Pode ser apagado; é recriado no próximo sorteio.
- Para manter o binário dentro do projeto, crie `.claude/settings.local.json` (fora do Git):

```json
{ "env": { "IMPECCABLE_HOME": "<caminho do projeto>\\.tools\\impeccable" } }
```

## Próprias

| Skill | Finalidade |
|---|---|
| `/start-session` | Recuperar o contexto e indicar a próxima atividade |
| `/finish-session` | Atualizar progresso, decisões, pendências e testes |
| `/prepare-commit` | Revisar alterações e sugerir mensagens, sem executar o commit |

## Avaliadas e não instaladas

| Recurso | Motivo |
|---|---|
| Plugin Superpowers completo | Hook em toda sessão e processo obrigatório de design; burocracia demais aqui |
| `frontend-design` (Anthropic) | Sobrepõe o Impeccable |
| `web-design-guidelines` (Vercel) | Sobrepõe o `audit` do Impeccable; licença não encontrada |
| Planning with Files | Duplica `docs/` e traz hooks e scripts extensos |
| `/review-security`, `/research-integration`, `/validate-claude-config` próprias | Cobertas por `/security-review` e a rule de segurança, por regra do CLAUDE.md, e por `/doctor` e `claude plugin validate` |

## Atualizar ou reinstalar

1. Baixe o repositório no commit desejado para uma pasta em `.tools/downloads`.
2. Compare com a versão atual e inspecione scripts, hooks, `allowed-tools` e comandos.
3. Substitua a pasta em `.claude/skills/` com aprovação do autor e atualize esta tabela.
4. Abra uma sessão nova e confirme que a skill aparece.
