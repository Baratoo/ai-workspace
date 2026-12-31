# Pesquisa

Consultas de 31/12/2026. Números de estrelas são aproximados.

## Ferramentas existentes

| Ferramenta | O que faz | Tecnologia |
|---|---|---|
| [CC Switch](https://github.com/farion1231/cc-switch) (165 mil, MIT) | Troca de provedores, MCP, Skills do GitHub e skills.sh, prompts, sessões; 20 ferramentas | Tauri |
| [Skills Manager](https://github.com/xingkongliang/skills-manager) (8 mil, MIT) | Biblioteca de Skills, presets, projetos, comparação com a origem, backup | Tauri |
| [Code Manager](https://github.com/maguowei/code-manager) (160, MIT) | Perfis, memória, Skills e sessões do Claude Code | Tauri |

**Conclusão:** importar Skills com um clique já é comum. O espaço está em mostrar, por projeto, o que vale e de onde vem; inspecionar antes de instalar; e ligar a história do ambiente de IA ao Git.

**Limite:** a comparação usou os READMEs; os produtos não foram testados. "Não encontrei" não significa que não existe.

## Claude Code

| Fato | Fonte |
|---|---|
| Precedência: gerenciada > linha de comando > projeto local > projeto > usuário | [settings](https://code.claude.com/docs/en/settings) |
| Configuração de projeto local: `.claude/settings.local.json` | [settings](https://code.claude.com/docs/en/settings) |
| CLAUDE.md são concatenados, do diretório mais alto ao atual; `CLAUDE.local.md` vem depois | [memory](https://code.claude.com/docs/en/memory) |
| CLAUDE.md gerenciado no Windows: `C:\Program Files\ClaudeCode\CLAUDE.md` | [memory](https://code.claude.com/docs/en/memory) |
| Importação com `@caminho`, até quatro níveis | [memory](https://code.claude.com/docs/en/memory) |
| `AGENTS.md` também pode ser lido no lugar do CLAUDE.md | [memory](https://code.claude.com/docs/en/memory) |
| Skills de mesmo nome: organização > pessoal > projeto | [skills](https://code.claude.com/docs/en/skills) |
| `~/.claude/skills/synced` é reservado às Skills do claude.ai | [skills](https://code.claude.com/docs/en/skills) |
| Subagents: o do projeto vence o pessoal, ao contrário das Skills | [sub-agents](https://code.claude.com/docs/en/sub-agents) |
| MCP: local e usuário em `~/.claude.json`; projeto em `.mcp.json` | [mcp](https://code.claude.com/docs/en/mcp) |
| Hooks de todos os escopos se somam; `disableAllHooks` desliga, menos os da organização | [hooks](https://code.claude.com/docs/en/hooks) |
| `allowManagedHooksOnly` e `managed-mcp.json` anulam os do usuário e do projeto | [hooks](https://code.claude.com/docs/en/hooks), [managed-mcp](https://code.claude.com/docs/en/managed-mcp) |
| Listas de settings se somam; `fallbackModel`, `modelPicker`, `availableModels` e `modelSettings` têm regras próprias | [settings](https://code.claude.com/docs/en/settings) |
| Não documentado: como objetos (`env`, `enabledPlugins`) se combinam entre escopos | [settings](https://code.claude.com/docs/en/settings) |
| Skill vence comando de mesmo nome; comando em subpasta vira `pasta:nome` | [skills](https://code.claude.com/docs/en/skills) |
| Política da organização no Windows: arquivos em `C:\Program Files\ClaudeCode`, registro e servidor | [managed-settings](https://code.claude.com/docs/en/managed-settings) |
| Em Skills, `` !`cmd` `` e blocos ` ```! ` rodam ao carregar, só no início da linha ou após espaço | [skills](https://code.claude.com/docs/en/skills) |
| Pasta de Skill com `.claude-plugin/plugin.json` carrega como plugin, com hooks, subagents e MCP | [skills](https://code.claude.com/docs/en/skills) |
| Permissões: negar, perguntar, permitir, nesta ordem; especificidade não importa | [permissions](https://code.claude.com/docs/en/permissions) |

## Plataforma

| Fato | Fonte |
|---|---|
| Spring Boot 4.2.1 aceita Java 17 a 27 | [requisitos](https://docs.spring.io/spring-boot/system-requirements.html) |
| Spring Boot 4.0 encerra o suporte aberto em 31/12/2026 | [endoflife.date](https://endoflife.date/spring-boot) |
| Electron 45 tem suporte até 27/04/2027 | [endoflife.date](https://endoflife.date/electron) |
| Protocolo próprio é recomendado no lugar de `file://` | [Electron Security](https://www.electronjs.org/docs/latest/tutorial/security) |
| `typescript-eslint` ainda não suporta TypeScript 7 | [issue 12518](https://github.com/typescript-eslint/typescript-eslint/issues/12518) |
| API do GitHub sem conta: 60 consultas por hora; árvore grande vem com `truncated` | [limites](https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api) |

## Fontes de Skills

| Fato | Fonte |
|---|---|
| A API do skills.sh exige token OIDC da Vercel; `/api/` é vedado a robôs | [API](https://skills.sh/docs/api), [robots.txt](https://skills.sh/robots.txt) |
| Pesquisa de repositórios sem conta: 10 por minuto; pesquisa de código exige conta | [search](https://docs.github.com/en/rest/search/search) |
| `topic:claude-skills` separa Skills de exercícios e bibliotecas melhor que palavras soltas | Comparação com "sql" e "testing" em 31/12/2026 |

## Git

| Fato | Fonte |
|---|---|
| A configuração de um repositório pode executar programas em `git status`, por `core.fsmonitor` e por filtros | [Sonar](https://www.sonarsource.com/blog/securing-developer-tools-git-integrations), [justinsteven](https://github.com/justinsteven/advisories/blob/main/2022_git_buried_bare_repos_and_fsmonitor_various_abuses.md) |
| `GIT_OPTIONAL_LOCKS`, `GIT_NO_LAZY_FETCH`, `GIT_ALLOW_PROTOCOL` e `GIT_CEILING_DIRECTORIES` | [git](https://git-scm.com/docs/git) |
| `GIT_CONFIG_COUNT` define configuração pelo ambiente, com precedência sobre os arquivos | [git-config](https://git-scm.com/docs/git-config) |

## Descobertas na implementação

- No Jackson 3, `boolean` primitivo ausente no JSON é erro; use `Boolean` em campos opcionais.
- Em desenvolvimento, o React inscreve efeitos duas vezes: uma consulta atrasada da primeira inscrição podia apagar o aviso de falha do serviço.
- No Windows, `Process.descendants()` de um processo já encerrado pode devolver programas alheios, porque os números são reaproveitados: 40 de 1.061 execuções em um experimento local. Encerre descendentes só com o processo vivo.
- `git log --since` ignora em silêncio datas depois de 2099; confira o período também fora do Git.
- O Git só chama o filtro `clean` em `status` quando o arquivo tem o mesmo tamanho e data diferente. Sem isso, um teste de filtro hostil passa sem provar nada.
- Na árvore do GitHub, pastas vêm sem `size`; o Jackson 3 recusa campo ausente em tipo primitivo. O teste com servidor falso só pegou isso depois da prova real.
- `Path.toRealPath()` aceita `NUL` e `CON` como se fossem arquivos da pasta; é preciso recusar nomes de dispositivo.
- Junctions do Windows aparecem em Java como `isOther()`, não como link simbólico.
- `app.process()` do Playwright com Electron é um `cmd.exe` intermediário no Windows.
- `page.evaluate()` ignora a CSP para `eval`; teste em outra tarefa (`setTimeout`).
- O `tar` sai com código 2 quando um filtro não encontra nada, mesmo tendo extraído o resto.

## Hooks, MCP e ajustes (confirmado em 31/12/2026)

- Hooks: 35 eventos e cinco tipos (`command`, `http`, `mcp_tool`, `prompt`, `agent`), em <https://code.claude.com/docs/en/hooks>.
- MCP: `${VAR}` e `${VAR:-padrão}` valem em `command`, `args`, `env`, `url` e `headers`. Sem tipo, a entrada é `stdio`. Remover um servidor remoto pelo comando apaga o login guardado. <https://code.claude.com/docs/en/mcp>
- Permissões: negar, depois perguntar, depois permitir, sem importar a especificidade nem o arquivo. `auto` e `bypassPermissions` como modo padrão só valem no pessoal.
- Política da organização: a primeira fonte vale sozinha, nesta ordem: servidor, registro `HKLM`, arquivos, registro `HKCU`. A organização pode optar pela soma.
- Skills e subagents são lidos das pastas acima até a raiz do repositório; em subagents, vale o mais próximo.
- Prova com o Claude Code 2.1.358, em configuração isolada e sem conta: Skill, subagent, hook e servidor MCP nos formatos que o aplicativo grava foram reconhecidos ao iniciar uma sessão; `add-json` e `remove` funcionaram pelo aplicativo.

- Cabeçalho de Skills: o executável do Claude Code 2.1.358 usa `^---\s*\n([\s\S]*?)---\s*\n?`, que aceita espaços depois dos traços. Observado no programa, não documentado.
- Ajustes que limitam ou ampliam: `sandbox.allowUnsandboxedCommands` vale `true` quando ausente; sem `allowedHttpHookUrls` e `httpHookAllowedEnvVars`, tudo é aceito. <https://code.claude.com/docs/en/settings-reference>

## GitHub App (confirmado em 31/12/2026)

- Login por código: `POST /login/device/code` e, no intervalo pedido, `POST /login/oauth/access_token`. `slow_down` soma 5 segundos ao intervalo. <https://docs.github.com/en/apps/creating-github-apps/authenticating-with-a-github-app/generating-a-user-access-token-for-a-github-app>
- `scope=offline_access` pede um token que vence, mesmo que o App não exija. O token vale 8 horas e o de renovação, 6 meses; renovar dispensa o segredo quando o login foi por código. <https://docs.github.com/en/apps/creating-github-apps/authenticating-with-a-github-app/refreshing-user-access-tokens>
- O cadastro aceita campos e permissões pela URL, menos o *Device Flow*, que é marcado à mão. <https://docs.github.com/en/apps/sharing-github-apps/registering-a-github-app-using-url-parameters>
- Resposta 304 a uma consulta condicional autenticada não gasta o limite. <https://docs.github.com/en/rest/using-the-rest-api/best-practices-for-using-the-rest-api>
- Client ID desconhecido recebe HTTP 404 ao pedir o código (prova real).
- A lista de issues da API inclui os Pull Requests; o aplicativo os retira, e uma página pode vir com menos itens.
