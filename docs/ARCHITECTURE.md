# Arquitetura

```text
┌──────────────── Electron ────────────────┐      ┌────────── Java 25 ──────────┐
│ React (sandbox)      Processo principal  │ HTTP │ Spring Boot                 │
│   fetch('/api/…') ─► app:// ─► Backend ──┼─────►│ filtro ► domínio ► SQLite   │
│   window.desktop ──► IPC restrito        │token │                 └► arquivos │
└──────────────────────────────────────────┘      └─────────────────────────────┘
```

## Responsabilidades

| Parte | Faz | Não faz |
|---|---|---|
| `frontend/` | Interface e estado de tela | Conhecer porta, token ou disco |
| `desktop/` | Janela, ciclo de vida do backend, seletor de pasta, repasse da API | Regra de negócio |
| `backend/` | Regras, arquivos, persistência, Git e integrações | Abrir janelas |

## Ciclo de vida

1. O Electron gera um token de 256 bits e inicia o Java com um ambiente mínimo.
2. O token vai na primeira linha do stdin e a chave dos dados, na segunda.
3. O Spring sobe em `127.0.0.1`, em porta livre escolhida pelo sistema, e escreve `AIW_READY <porta>` no stdout.
4. A interface, que já está aberta, recebe o estado `ready` por IPC e começa a consultar a API.
5. Ao sair, o Electron fecha o stdin; o Spring encerra. Passados 5 s, o processo é finalizado à força.

Se o Electron cair, o sistema fecha o stdin e o backend termina sozinho. Se o backend cair ou não iniciar em 60 s, a interface explica e oferece reinício e logs. Uma segunda instância apenas traz a primeira para a frente.

## Comunicação

- A interface usa URLs relativas (`/api/...`) no protocolo `app://bundle`. O processo principal só repassa método e caminho presentes em `INTERFACE_ROUTES`.
- Adicionar pasta ou projeto individual e obter o caminho de um projeto ficam fora da lista: só o processo principal chama, após o seletor nativo ou para abrir outro programa.
- Erros seguem `application/problem+json`, com `detail` exibível e `code` estável.

## Dados

`%APPDATA%\AI Workspace\data` (no desenvolvimento, `AI Workspace Dev`):

- `ai-workspace.db`: SQLite em WAL, migrado pelo Flyway na inicialização.
- `backups/`: versões anteriores dos arquivos gravados pelo aplicativo.
- `objects/`: conteúdo cifrado de antes e depois de cada operação.
- `removed-skills/`: Skills removidas pela versão 0.1.
- `logs/backend.log` e `logs/desktop.log`, com rotação.

Desinstalar o aplicativo não apaga esses dados.

## Backend

Monólito modular, um pacote por domínio, com classes restritas ao pacote. Hoje: `system`, `workspace` (autorização) `project` (cadastro e busca) `claude` (inventário e precedência) `instructions` (CLAUDE.md) `skill` (Skills, inspeção e importação), `git` (consultas) `history` (linha do tempo) e `github` (consultas à API do GitHub). O acesso a disco passa por `AuthorizedPathResolver`: a pasta de um projeto é sempre resolvida a partir da pasta autorizada.

## Distribuição

`jlink` gera um runtime só com os módulos necessários. O `electron-builder` empacota Electron, interface, JAR e runtime em um instalador NSIS por usuário, sem privilégio de administrador.

## Inventário do Claude Code

`InventoryService` lê, a cada abertura da aba, o que o Claude Code encontraria no projeto. Nada fica guardado. `Precedence` contém as regras de quem vence, uma por tipo de recurso, e `SettingsKeys` a tabela oficial de chaves. Acima da pasta autorizada nada é lido. A configuração pessoal entra só com consentimento.

## Importação de Skills

```text
endereço ─► commit ─► árvore ─► arquivos (SHA-1 conferido) ─► inspeção ─► confirmação ─► destino
             api.github.com        raw.githubusercontent.com      memória do backend
```

São de 2 a 5 consultas à API, dentro do limite de 60 por hora sem conta; os arquivos não contam. Com conta, os arquivos vêm pela API, para alcançar repositórios privados. `AIW_GITHUB_URL` troca o GitHub por um falso, só no desenvolvimento.

## Conjunto de alterações

```text
pedido ─► prévia com diferenças ─► confirmação ─► cofre cifrado ─► registro pendente ─► arquivos ─► concluído
                                                                                     └─ falhou ou caiu? volta ao que era
```

Cada módulo monta um `Draft` com o conteúdo de antes e de depois; `ChangeService` cuida do resto. `ChangeListener` mantém registros próprios em dia, como a origem de uma Skill, inclusive ao desfazer. `WideningCheck` diz se um arquivo amplia permissões; há um para ajustes e outro para Skills e subagents. As mil operações mais recentes ficam guardadas.

`userData/data-key` tem a chave, cifrada pelo Windows. Sem ela o serviço não abre.

## Templates

O ambiente de um projeto é lido como uma lista de peças (`EnvironmentItem`): tipo, chave e conteúdo. A mesma chave em dois lugares é "a mesma coisa", e assim aplicar um template e comparar projetos usam o mesmo código, em `EnvironmentService`.

| Peça | Chave | Conteúdo |
|---|---|---|
| Instruções, rule, Skill, subagent | Caminho | Arquivos de texto |
| Hook | Evento, filtro e impressão digital | Manipulador |
| Permissão | Lista e regra | A regra |
| Ajuste, servidor MCP | Nome | Trecho do JSON |

O template é guardado e exportado no mesmo formato: `{ "format": "ai-workspace-template", "version": 1, "name", "description", "items" }`.

## GitHub

```text
interface ─► app:// ─► processo principal ─► backend ─► api.github.com
                       anexa o token         GitHubToken (uma requisição)
```

`GitHubAccount`, no processo principal, faz o login por código, guarda o token cifrado e o renova. No backend, `GitHubApi` é o único que fala com a API: limites, cache condicional (ETag) e erros. `GitHubService` converte as respostas em listas do mesmo formato. A importação de Skills usa o mesmo `GitHubApi`.

## Git e linha do tempo

`GitReader` faz as consultas ao histórico; `GitService` monta as telas. A linha do tempo une três fontes, sem copiar uma na outra:

| Fonte | O que traz |
|---|---|
| Git | Commits, com as mudanças do ambiente de IA descritas por `EnvironmentDiff` e `ConfigDiff` |
| `operation` | O que o aplicativo gravou, com desfazer |
| `observation` | Arquivos fora do Git: `CLAUDE.local.md`, `settings.local.json`, `~/.claude` e projetos sem repositório |

Limites do registro local: 50 versões por arquivo e 50 MB no total. Quem guarda conteúdo em `objects/` implementa `ObjectReferences`.
