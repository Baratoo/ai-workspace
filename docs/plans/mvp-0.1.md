# AI Workspace: plano do MVP 0.1

## Contexto

A Fase 0 está concluída e o CI passou em todas as etapas na `main` (commit `521fb30`) e no PR #1. Hoje o aplicativo só autoriza pastas e lista arquivos. O MVP precisa responder em segundos **"o que está configurado neste projeto e de onde vem?"** e permitir instalar uma Skill de terceiros com segurança.

Este plano cobre os seis módulos de `docs/MVP.md`. A execução é sequencial e autônoma. Arquitetura, identidade visual (três colunas, âmbar) e as decisões 1 a 16 ficam como estão.

**Já decidido por você:** branch `feat/mvp-0.1`, um commit por módulo validado, push da branch e um Pull Request. O merge na `main` fica com você. O PR #1 (Maven 3.10.3) é aceito antes de começar.

## 1. O que você verá no final

| Área | Conteúdo |
|---|---|
| **Projetos** (tela inicial) | Lista à esquerda com nome, caminho, branch e pendências. À direita, abas: **Visão geral**, **Configurações**, **Instruções** (CLAUDE.md), **Skills** e **Arquivos** |
| **Pastas** | Pastas autorizadas e a opção de incluir sua configuração pessoal do Claude Code |
| **Diagnóstico** | O atual, mais a situação do Git |

A tela de arquivos existente vira a aba Arquivos. Nenhuma aba aparece antes de funcionar.

## 2. Questões pendentes resolvidas

### Projetos

| Questão | Recomendação | Por quê |
|---|---|---|
| Sinais de projeto | **Claude Code:** `.claude`, `CLAUDE.md`, `CLAUDE.local.md`, `AGENTS.md`, `.mcp.json`. **Git:** `.git`. **Tecnologia:** `pom.xml`, `build.gradle(.kts)`, `package.json`, `*.dproj`, `*.groupproj`, `*.sln`, `*.csproj`, `pyproject.toml`, `go.mod`, `Cargo.toml`, `composer.json` | Basta um sinal. Cobre Delphi, Java e web |
| Profundidade | Até 3 níveis abaixo da pasta escolhida, com teto de 20 mil pastas e 10 s | Cobre `Projetos\Cliente\App`. Se o teto for atingido, a tela avisa que a busca foi parcial |
| Ignorar | Links e junctions, pastas iniciadas por ponto, `node_modules`, `target`, `build`, `dist`, `out`, `bin`, `obj`, `vendor`, `venv`, `__history`, `__recovery` | Dependências contêm milhares de falsos projetos |
| Monorepo | Ao achar um projeto, não desce mais. Um subprojeto pode ser adicionado individualmente | `IA-Workspace` conta como um, não quatro |
| Entrada na lista | **Após confirmação**, com todos os encontrados já marcados | Um clique resolve, e você descarta o que não interessa |
| Novos e sumidos | Botão "Procurar projetos" mostra os novos. Pasta ausente fica como "não encontrada" até você remover | Um HD desconectado não apaga cadastro |
| Duplicidade | O caminho real é único, sem diferenciar maiúsculas. Projeto já cadastrado aparece como "já adicionado" | Vale para as duas formas de adicionar |
| Remover | Tira só do aplicativo. Remover uma pasta avisa quais projetos saem junto | Nada é apagado do disco |
| Pastas autorizadas na versão 0.0.1 | Continuam autorizadas, com "Procurar projetos" disponível | Migração sem perda |

**Abrir em:** Explorador, PowerShell, VS Code e IntelliJ, mostrando só os instalados. A interface envia apenas o ID do projeto e o destino; o processo principal obtém o caminho com o backend.

### Inventário de configurações

- **Sua configuração pessoal (`~/.claude`) está fora das pastas autorizadas.** O aplicativo pede permissão uma vez, com diálogo nativo e leitura apenas. Sem ela, o inventário mostra o projeto e avisa que está incompleto.
- **`~/.claude.json`:** leitura por streaming só de `mcpServers`, geral e do projeto. O resto do arquivo é descartado sem ser guardado.
- **Mascaramento:** em `env` e cabeçalhos aparecem só os nomes. De MCP, só nome, tipo, programa ou host, e a quantidade de argumentos. Comandos de hooks aparecem com trechos parecidos com credenciais ocultados; isso é heurístico e estará documentado.
- **Precedência conforme o recurso**, porque não existe regra única:

| Recurso | Regra oficial |
|---|---|
| Settings | Gerenciada > local > projeto > usuário; listas são combinadas, com exceções documentadas |
| CLAUDE.md, rules e hooks | Somam-se, não se substituem |
| `AGENTS.md` | Só é lido, por padrão, quando não há CLAUDE.md do projeto |
| Skills | Gerenciada > pessoal > projeto; Skill vence comando de mesmo nome |
| Subagents | Gerenciado > projeto > pessoal |
| MCP | Local > projeto > usuário |

- Cada item mostra **em vigor**, **substituído por…** ou **somado**, com arquivo e escopo. Chave que o aplicativo não conhece aparece como "regra não verificada", sem adivinhar.
- **Gerenciado pela organização:** lê os arquivos de `C:\Program Files\ClaudeCode`, somente leitura. **Limite:** políticas por registro do Windows ou pelo servidor da Anthropic não serão lidas, e a tela dirá isso. Plugins e Skills do claude.ai também ficam fora, com aviso.

### CLAUDE.md

- Editáveis: `CLAUDE.md`, `.claude/CLAUDE.md` e `CLAUDE.local.md` do projeto, inclusive criar o que não existe. O pessoal e o gerenciado são somente leitura.
- **Fluxo:** editar → ver diferenças → salvar. O servidor confere o hash da versão aberta. Se o arquivo mudou por fora, nada é gravado e você escolhe entre recarregar ou comparar, sem perder seu texto.
- **Gravação:** backup → arquivo temporário na mesma pasta → nova conferência do hash → troca atômica. BOM e final de linha são preservados.
- **Só leitura, com o motivo na tela:** arquivo que é link, que não é UTF-8, com finais de linha misturados, protegido contra gravação ou maior que 512 KB.
- **Backups:** 20 por arquivo, em `data\backups`, com tela para comparar e restaurar. Restaurar também gera backup.
- Editor de texto simples, com fonte monoespaçada. Sem CodeMirror.

### Skills e importação

- **Lista** por escopo (projeto, pessoal, gerenciada), com `SKILL.md`, arquivos auxiliares, nomes sobrepostos e comandos antigos de `.claude/commands`. Conteúdo sempre como texto, nunca como HTML.
- **Origem:** URL pública do `github.com` apontando para repositório, pasta ou `SKILL.md`. Se houver várias Skills, você escolhe uma. Repositório privado fica para a versão 0.5.
- **Download sem ZIP:** a API resolve o commit e lista a árvore; os arquivos da Skill vêm de `raw.githubusercontent.com` naquele commit. Cada um é conferido com o hash do Git. Isso elimina bombas de compressão e baixa só o necessário. São cerca de 2 a 4 chamadas por importação, no limite anônimo de 60 por hora.
- **Limites:** 200 arquivos, 1 MB por arquivo, 10 MB no total. Recusa links, submódulos, nomes inválidos no Windows, nomes que só diferem por maiúsculas e nomes reservados pelo Claude Code.
- **Inspeção antes de instalar:** scripts e binários, `hooks`, `allowed-tools`, comandos `` !`…` `` que rodam ao carregar a Skill, `context: fork`, licença e links externos. Skill com `.claude-plugin` é **recusada no MVP**, porque pode trazer hooks e servidores MCP próprios. A tela diz que a inspeção aponta riscos, mas não garante segurança.
- **Instalação:** os bytes instalados são exatamente os mostrados, guardados em área temporária do aplicativo. Vai para `.claude/skills/<nome>` **do projeto escolhido**, por renomeação atômica. Se o nome já existe, recusa; atualização é da 0.2. Avisa se uma Skill pessoal de mesmo nome for prevalecer.
- **Registro:** URL, commit, hash e data no banco. A tela indica se os arquivos mudaram depois.
- **Remover:** só Skills importadas pelo aplicativo. Vão para o backup e podem ser restauradas.

### Git

A pesquisa mostrou um risco maior que o previsto: um repositório malicioso pode executar programas com um simples `git status`, também por **filtros** (`filter.*.clean`), não só por `core.fsmonitor`.

- Git CLI com argumentos fixos, sem shell, com ambiente mínimo, sem prompt, tempo limite de 5 s e no máximo dois processos simultâneos.
- Antes do `status`, lê a configuração do repositório e neutraliza os filtros que ela define. Desativa `fsmonitor`, hooks, submódulos, download sob demanda e todos os protocolos de rede. Se a leitura falhar, não roda o `status`.
- Recusa `.git` que aponte para a rede e não procura repositório acima da pasta autorizada.
- O executável vem de caminho absoluto, nunca da pasta do projeto.
- Mostra branch (ou commit, se destacado) e quantidade de alterações. Sem Git instalado, o resto funciona.

## 3. Mudanças técnicas

**Backend**, um pacote por domínio, em `backend/src/main/java/dev/aiworkspace/`:

| Pacote | Conteúdo |
|---|---|
| `workspace` (ampliar) | `AuthorizedPathResolver` continua como único ponto de texto para caminho; ganha resolução para gravação e as raízes pessoal e gerenciada |
| `project` | Descoberta, cadastro e tecnologias |
| `claude` | Leitura dos formatos, inventário e precedência |
| `instructions` | Leitura e gravação do CLAUDE.md |
| `skill` | Listagem, importação, instalação e remoção |
| `git` | Execução segura e estado |
| `shared` (ampliar) | Gravação atômica, backup e erro com `code`, hoje em `WorkspaceException` |

**Banco:** novas migrações Flyway para `project`, consentimento da configuração pessoal, `file_backup` e `installed_skill`. A `V1` não muda.

**Desktop:**
- `app-protocol.ts` passa a repassar corpo JSON, até 2 MB, somente nas rotas que precisam. Cada rota nova entra em `INTERFACE_ROUTES` com teste.
- `bridge.ts` ganha adicionar projeto ou diretório, autorizar a configuração pessoal, abrir projeto e abrir a origem de uma Skill (só `https://github.com/`).
- `backend.ts` passa ao Java os caminhos do Git e do Claude Code.

**Frontend:** `features/{projects,settings,instructions,skills}`, reaproveitando `useLoad`, `Button`, `PathBar` e `DirectoryContents`. Sem roteador nem React Query: o estado de tela ainda é pequeno.

**Dependências:** apenas `diff` (jsdiff) no frontend, porque um algoritmo próprio de diferenças seria reinventar algo já testado. YAML (SnakeYAML, em modo seguro), JSON (Jackson) e HTTP já vêm com Spring e Java. No `jlink`, incluo `jdk.crypto.mscapi` se for necessário para usar os certificados do Windows.

## 4. Etapas

Cada etapa só avança com testes, documentação e CI aprovados.

| # | Etapa | Entrega e prova principal |
|---|---|---|
| 0 | **Preparação** | Aceitar o PR #1, criar a branch, salvar o plano em `docs/plans/mvp-0.1.md`, repasse de corpo JSON e peças comuns |
| 1 | **Projetos** | As duas formas de adicionar, busca, abas e "abrir em". Prova: monorepo, junction, duplicidade, HD ausente, migração de banco da 0.0.1 |
| 2 | **Inventário** | Configurações com escopo e precedência. Prova: cada regra da tabela acima e nenhum segredo de teste em resposta, log ou banco |
| 3 | **CLAUDE.md** | Editar, comparar, salvar, restaurar. Prova: mudança externa, falha no meio da gravação, BOM, CRLF, link, não UTF-8 |
| 4 | **Skills instaladas** | Lista, conteúdo, sobreposição. Prova: YAML inválido, nomes repetidos, comandos antigos |
| 5 | **Importação** | URL → inspeção → instalar → remover → restaurar. Prova: servidor falso com conteúdo malicioso, mais uma importação real em projeto temporário |
| 6 | **Git** | Branch e pendências. Prova: repositórios com `fsmonitor`, filtro, hook e submódulo hostis, confirmando que nada executa |
| 7 | **Fechamento** | Versão 0.1.0, revisão de segurança completa, `audit` e `polish` do Impeccable, instalador, atualização sobre a 0.0.1, documentos e PR pronto |

**Skills em uso:** `java-springboot` e `spring-boot-testing` no backend; `react-best-practices` e `impeccable` (modo Operate) nas telas; `test-driven-development` nas regras de segurança, precedência e gravação; `systematic-debugging` em falhas; `verification-before-completion` antes de cada commit; `/security-review` nas etapas 1, 2, 3, 5 e 6.

**Identidade visual:** não haverá nova pausa para escolha. A ideia da barra de caminho, mostrar de onde vem e até onde vale, será aplicada às telas de escopo.

## 5. Verificação

- **A cada módulo:** lint, tipos, formatação, testes de backend, de interface e no Electron real, em paralelo quando independentes; capturas nos temas claro e escuro; axe; navegação por teclado; CI no PR.
- **Percurso final no Electron:** adicionar um diretório com vários projetos → ver configurações → editar o CLAUDE.md → provocar conflito externo → restaurar → importar uma Skill → remover → conferir o Git.
- **Sem internet:** tudo funciona, menos a importação, que explica o motivo.
- **Instalador:** `pnpm verify:package`, sem Java no ambiente, mais a atualização da 0.0.1 para a 0.1.0 mantendo os dados.
- **Compatibilidade:** uma sessão nova do Claude Code reconhece a Skill instalada pelo aplicativo.
- **Seus arquivos ficam fora dos testes.** Tudo roda em pastas temporárias, com uma configuração pessoal falsa. Não vou abrir seu `~/.claude.json` nem gravar nos seus projetos.

## 6. Riscos

| Risco | Tratamento |
|---|---|
| Formatos do Claude Code mudam | Leitura tolerante; o que não for reconhecido é mostrado como tal; fontes em `RESEARCH.md` |
| Precedência com exceções demais | Implementar só regras com fonte oficial; o restante fica como "não verificada" |
| Skill maliciosa que a inspeção não detecta | Nunca executar, mostrar tudo e não prometer segurança |
| Git com nova forma de executar comando | Lista de bloqueios testada e limite documentado em `SECURITY.md` |
| Backup guarda um segredo que você escreveu no CLAUDE.md | Fica só no seu perfil do Windows, com retenção limitada e aviso na documentação |
| Windows limpo e assinatura digital | Continuam **não verificados** e fora do MVP |

## 7. O que sua aprovação autoriza

- Implementar as etapas 0 a 7 em sequência, com a dependência `diff`.
- Merge do PR #1, criação da branch, um commit por módulo (e correções), push da branch e abertura do Pull Request.
- Instalar e desinstalar o aplicativo temporariamente para teste e baixar uma Skill pública para um projeto temporário.

**Não autoriza:** merge na `main` além do PR #1, tag, release, publicação, mudanças em configurações globais ou em outros projetos.

As permissões do projeto pedem confirmação em cada `git commit`, `git push` e `gh pr`. Vou manter essa proteção, então esses pedidos podem aparecer durante a execução.

**Só vou parar se** houver mudança de arquitetura, decisão de produto que não dê para inferir, operação sem autorização ou um impedimento que eu não consiga resolver.
