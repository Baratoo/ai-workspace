# Segurança

## O que protegemos

Arquivos dos projetos, configurações do Claude Code, credenciais (GitHub, MCP) e a integridade do que for instalado.

## Barreiras atuais

| Ameaça | Proteção | Onde é testada |
|---|---|---|
| Site aberto no navegador chama a API | Loopback, token, `Host` exato e recusa de qualquer `Origin` | `LocalApiSecurityFilterTest` |
| Outro programa descobre a API | Token de 256 bits por execução, fora de argumentos, ambiente e logs | `LocalApiSecurityFilterTest`, `verify:package` |
| Interface comprometida lê arquivos do pacote ou do disco | `app://` serve por índice de arquivos fixo; texto da URL nunca vira caminho | `app-protocol.test.ts`, `security.spec.ts` |
| Interface comprometida chama rotas indevidas | Lista de rotas permitidas; o resto é negado | `app-protocol.test.ts`, `security.spec.ts` |
| Interface autoriza uma pasta sozinha | Só o processo principal, após o seletor nativo | `security.spec.ts` |
| Nome de pasta vira comando ao abrir no terminal | Caminho só como diretório de trabalho; programas por caminho absoluto; a interface envia ID e nome do programa | `programs.spec.ts` |
| Corpo de requisição abusivo | Só JSON, só nas rotas que precisam, até 2 MB | `app-protocol.test.ts` |
| Projeto trocado por link depois do cadastro | Caminho real conferido a cada uso | `ProjectApiTest` |
| Interface lê a configuração pessoal sozinha | Consentimento em diálogo nativo; rota bloqueada para a interface | `security.spec.ts`, `app-protocol.test.ts` |
| Segredo aparece na tela, em log ou no banco | `env`, cabeçalhos e argumentos MCP só por nome ou quantidade; o resto passa pelo `Redactor`; erro de JSON mostra só a linha | `InventoryApiTest`, `RedactorTest` |
| Perder uma edição feita em outro programa | Hash da versão revisada conferido antes e logo antes da troca | `SafeWriterTest`, `instructions.spec.ts` |
| Falha no meio de uma mudança em vários arquivos | Os já gravados voltam ao que eram, na hora ou, se o aplicativo caiu, na abertura seguinte. O que mudou depois não é tocado | `ChangeServiceTest` |
| Gravar algo diferente do que foi revisado | A prévia tem impressão digital, conferida na confirmação | `ChangeServiceTest` |
| Interface altera `~/.claude` sozinha | Permissão própria em diálogo nativo, conferida de novo na gravação | `ChangeServiceTest`, `app-protocol.test.ts` |
| Permissão ampliada ao importar, atualizar, copiar, restaurar ou desfazer | Conferida em toda gravação, com aceite próprio | `ConfigApiTest`, `ResourceApiTest`, `ImportApiTest` |
| Cadastrar a pasta do usuário como projeto e, por ela, alterar `~/.claude` | Recusa pelo caminho real, no cadastro e a cada uso | `ProjectApiTest` |
| Cabeçalho YAML que o Claude Code lê e a inspeção não | Mesma abertura aceita pelo Claude Code; o que não se interpreta é apontado | `FrontMatterEditorTest` |
| Credencial em uma versão guardada | AES-GCM, com chave protegida pelo Windows; prévias de JSON com valores ocultos | `ChangeServiceTest`, `DataCipherTest` |
| Queda no meio da gravação | Arquivo temporário descarregado no disco e renomeação atômica | `SafeWriterTest` |
| Arrepender-se de uma gravação | 20 versões por arquivo, com comparação e restauração | `InstructionsApiTest` |
| Gravar por meio de link | Pasta e arquivo de destino não podem ser link para fora | `SafeWriterTest` |
| Conteúdo de Skill vira código na interface | Mostrado sempre como texto; nada é interpretado como HTML ou Markdown | `ProjectResources.test.tsx` |
| Conteúdo diferente do commit escolhido | SHA-1 do Git conferido em cada arquivo; HTTPS sem redirecionamento | `ImportApiTest` |
| Skill escreve fora da própria pasta | Recusa de `..`, links, submódulos, dispositivos, `:`, `.git` e nomes que se confundem no Windows | `ImportApiTest` |
| Instalar algo diferente do que foi mostrado | Impressão digital do conjunto inspecionado | `ImportApiTest` |
| Skill pela metade no projeto | `SKILL.md` entra por último e sai primeiro | `ChangeService` |
| Remoção apaga arquivos de outro lugar | Recusa pastas com link; cópia antes de remover | `ImportApiTest` |
| Interface abre um endereço qualquer | Só `https://github.com/` | `github-url.test.ts` |
| `git status` executa programa do repositório | `fsmonitor`, hooks, filtros, submódulos, rede e download sob demanda anulados; provado com repositórios hostis e controle no Git comum | `GitApiTest` |
| Histórico do Git executa programa do repositório | Diff externo, `textconv`, verificação de assinatura e busca de objetos anulados; cada comando novo tem teste hostil com controle | `GitHistoryApiTest` |
| Entrada vira opção do Git ou lê `.git` | Versão só por hash ou branch que existe; caminho literal, sem `..` nem `.git` | `GitHistoryApiTest` |
| Senha no endereço de um remoto | Usuário e senha retirados antes de sair do backend | `GitHistoryApiTest` |
| Segredo no histórico | Ajustes e MCP descritos com valores ocultos, inclusive nos registros locais | `TimelineApiTest` |
| Repositório faz o Windows enviar credenciais à rede | Recusa de caminhos de rede em `.git` e na configuração, e de qualquer `alternates` | `GitApiTest` |
| Encerrar um programa do usuário por engano | Só encerra o Git enquanto ele está rodando; o Windows reaproveita números de processo | `GitRunnerTest` |
| Executar um `git.exe` plantado | Caminho absoluto, sem procurar na pasta do projeto | `programs.test.ts` |
| Escapar da pasta autorizada | Recusa de `..`, caminhos absolutos, rede, `:` e dispositivos do Windows; comparação pelo caminho real | `AuthorizedPathResolverTest` |
| Link ou junction leva para fora | Exibido como link, nunca seguido | `AuthorizedPathResolverTest`, `ProjectDiscoveryTest` |
| Injeção de script | CSP sem script embutido, sem `eval` e sem rede externa | `security.spec.ts` |
| Escalada pelo Electron | `contextIsolation`, `sandbox`, sem Node na página, navegação, janelas e permissões negadas, IPC com origem validada, fuses | `security.spec.ts`; os fuses são aplicados no empacotamento |
| Variáveis de ambiente alteram o backend | Só seis variáveis são herdadas; configuração lida apenas do JAR | Revisão de código |

## Hooks, ajustes e MCP

- **Hooks nunca são executados** pelo aplicativo. A revisão avisa que vão rodar sozinhos no Claude Code e aponta padrões perigosos.
- Valores de cabeçalhos e de `env` não chegam à interface. O marcador `•••` que volta mantém o valor do disco e nunca é gravado. Se o endereço ou o programa muda, o valor precisa ser preenchido de novo.
- Credencial nova é recusada: só `${VARIAVEL}`. Ao copiar um servidor, valores escritos no arquivo viram variáveis; se a credencial estiver em argumento ou endereço, a cópia é recusada.
- Mudança que amplia permissões (regra de permitir, regra de negar removida, modo mais permissivo, sandbox desligado, ferramentas e hooks de Skill, modo e servidores de subagent) exige aceite próprio.
- `claude mcp` roda sem shell, com argumentos em lista montados pelo backend, depois de um diálogo nativo que mostra o comando. A rota que os monta não está ao alcance da interface.
- Da saída de `claude mcp get` só passam as linhas de situação: o resto repete variáveis e cabeçalhos.
- O teste HTTP não envia credenciais e não segue redirecionamentos.
- A interface pode perguntar se uma variável existe, nunca o valor.

## Templates

- Entram só arquivos do escopo do projeto. Os locais e os pessoais ficam de fora.
- Valores de `env` dos ajustes nunca entram. Em servidores MCP, valores escritos no arquivo viram `${VARIAVEL}`.
- Texto que parece ter credencial bloqueia o item e mostra o arquivo e a linha, na criação, na importação e na exportação.
- O arquivo importado é dado de terceiro: até 4 MB, JSON sem chaves repetidas, e cada item passa pelas mesmas regras de caminho, cabeçalho, hook, permissão, chave e servidor. Um item inválido recusa o arquivo inteiro.
- Importar só guarda o template. Aplicar mostra as diferenças, os comandos que passam a rodar e exige aceite próprio se ampliar permissões.
- As rotas de importar e exportar não estão ao alcance da interface: o caminho vem do diálogo nativo.

## GitHub

- O login é por código, na página do GitHub. O aplicativo nunca pede senha, token ou segredo do App.
- As permissões sugeridas são só de leitura. Nenhuma rota do aplicativo altera algo no GitHub.
- O token fica em `userData/github-token`, cifrado pelo Windows. Sem essa proteção, a conta não conecta.
- Só o processo principal o conhece. Ele o anexa às rotas marcadas em `INTERFACE_ROUTES`; cabeçalhos enviados pela interface são descartados. No backend, dura uma requisição.
- O token só é enviado à API do GitHub, sem seguir redirecionamentos. O cache de respostas é separado por conta e fica em memória.
- Vence em 8 horas e é renovado. Se o GitHub recusar a renovação, o acesso local é apagado.
- Provas: `github-account.test.ts`, `GitHubApiTest`, `app-protocol.test.ts` e `github.spec.ts`, que procura o token na página, no console e em todos os arquivos do perfil.

## Limites conhecidos

- Desconectar não revoga a autorização: quem já tivesse copiado o token poderia usá-lo até vencer. A tela leva à página de revogação.
- As permissões são definidas no cadastro do GitHub App. O aplicativo não confere se alguém marcou permissões de escrita; ele apenas não as usa.

- Ampliação de permissões é avaliada por arquivo, sem somar os outros escopos. Servidor MCP e hook novos têm avisos próprios, mas não o aceite.
- Trocar só os argumentos de um servidor MCP mantém os valores ocultos dele.
- **A busca por credenciais em templates é heurística.** Confira o arquivo exportado antes de compartilhar.
- A lista de comandos perigosos reconhece padrões conhecidos. Não apontar nada não significa que o hook é seguro.
- Testar um servidor MCP pessoal ou local inicia o programa dele, com as suas credenciais.
- A política do registro é lida quando o serviço local inicia; texto com acento pode aparecer trocado.
- Uma versão futura do Git pode criar outra forma de executar programas pela configuração. As proteções conhecidas são as listadas acima.
- **A inspeção de Skills não prova que uma Skill é segura.** Instruções em texto comum também podem levar o Claude a agir mal. Leia os arquivos.
- Em redes que trocam os certificados HTTPS, a importação pode falhar: o Java embutido usa a própria lista de autoridades.
- **As versões guardadas são cifradas, mas a chave é do seu usuário do Windows.** Outro programa rodando como você poderia obtê-la. As da versão 0.1 não eram cifradas e somem conforme são substituídas.
- Entre a última conferência e a troca do arquivo há uma janela de milissegundos. O arquivo trocado herda as permissões da pasta.
- **O mascaramento é heurístico** em textos livres, como comandos de hooks e permissões. Uma credencial em formato desconhecido pode aparecer na tela.
- **Programas maliciosos com o mesmo usuário do Windows** já podem ler os mesmos arquivos e a memória do aplicativo. O token não protege contra isso.
- Entre validar um caminho e usá-lo há uma janela mínima. Explorá-la exige já poder alterar a pasta.
- O instalador não é assinado.
- O banco e os logs não são criptografados. Contêm caminhos de pastas e o conteúdo dos templates, que passa pela busca de credenciais.

## Regras para o que vem

- **Gravação:** sempre por `ChangeService`, que usa `SafeWriter`. Propriedades desconhecidas são preservadas.
- **Git:** só por `GitRunner`, depois de `GitRepositoryInspector`. Comando novo exige teste hostil, com controle no Git comum.
- **Credenciais:** `safeStorage` do Electron (DPAPI). Nunca em SQLite, logs, backups ou histórico.
- **Permissões:** nunca ampliar automaticamente.
