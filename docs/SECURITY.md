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
| Queda no meio da gravação | Arquivo temporário descarregado no disco e renomeação atômica | `SafeWriterTest` |
| Arrepender-se de uma gravação | 20 versões por arquivo, com comparação e restauração | `InstructionsApiTest` |
| Gravar por meio de link | Pasta e arquivo de destino não podem ser link para fora | `SafeWriterTest` |
| Conteúdo de Skill vira código na interface | Mostrado sempre como texto; nada é interpretado como HTML ou Markdown | `SkillsView.test.tsx` |
| Escapar da pasta autorizada | Recusa de `..`, caminhos absolutos, rede, `:` e dispositivos do Windows; comparação pelo caminho real | `AuthorizedPathResolverTest` |
| Link ou junction leva para fora | Exibido como link, nunca seguido | `AuthorizedPathResolverTest`, `ProjectDiscoveryTest` |
| Injeção de script | CSP sem script embutido, sem `eval` e sem rede externa | `security.spec.ts` |
| Escalada pelo Electron | `contextIsolation`, `sandbox`, sem Node na página, navegação, janelas e permissões negadas, IPC com origem validada, fuses | `security.spec.ts`; os fuses são aplicados no empacotamento |
| Variáveis de ambiente alteram o backend | Só seis variáveis são herdadas; configuração lida apenas do JAR | Revisão de código |

## Limites conhecidos

- **Backups guardam o arquivo inteiro.** Se você escreveu uma senha no CLAUDE.md, ela também está em `data\backups`, na sua pasta de usuário.
- Entre a última conferência e a troca do arquivo há uma janela de milissegundos. O arquivo trocado herda as permissões da pasta.
- **O mascaramento é heurístico** em textos livres, como comandos de hooks e permissões. Uma credencial em formato desconhecido pode aparecer na tela.
- **Programas maliciosos com o mesmo usuário do Windows** já podem ler os mesmos arquivos e a memória do aplicativo. O token não protege contra isso.
- Entre validar um caminho e usá-lo há uma janela mínima. Explorá-la exige já poder alterar a pasta.
- O instalador não é assinado.
- O banco e os logs não são criptografados. Contêm caminhos de pastas, nunca conteúdo ou segredos.
- O instalador é gerado com dependências de build que têm alertas conhecidos (ver [PROGRESS.md](PROGRESS.md)). Nenhuma vai para o aplicativo.

## Regras para o que vem

- **Gravação:** sempre por `SafeWriter`, com backup por `FileBackups`. Propriedades desconhecidas são preservadas.
- **Importação de Skills:** commit fixado, limites de tamanho e quantidade, sem links, nada executado, conteúdo mostrado antes de instalar.
- **Git:** CLI só de leitura, argumentos fixos, com `core.fsmonitor`, diff externo e textconv desativados, porque a configuração de um repositório pode executar programas.
- **Credenciais:** `safeStorage` do Electron (DPAPI). Nunca em SQLite, logs, backups ou histórico.
- **Permissões:** nunca ampliar automaticamente.
