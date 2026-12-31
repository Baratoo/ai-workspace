# Decisões

Decisões de 31/12/2026. As de 1 a 15 são da Fase 0; da 16 à 30, do MVP; da 31 em diante, das versões seguintes.

| # | Decisão | Motivo | Alternativa descartada |
|---|---|---|---|
| 1 | Electron | Ciclo de vida do Java em TypeScript, Chromium previsível, sem terceira linguagem | Tauri: instalador menor, mas exige Rust e C++; o runtime Java reduz essa vantagem |
| 2 | O processo principal repassa a API | Token e porta fora da interface, mesma origem, sem CORS | Interface chamar `127.0.0.1` direto |
| 3 | Porta 0 e aviso pelo stdout | Sem conflito nem corrida por porta | Porta fixa ou sorteada antes |
| 4 | Token e encerramento pelo stdin | Segredo invisível a outros processos e nenhum Java órfão no Windows | Variável de ambiente; rota de desligamento |
| 5 | Índice fixo de arquivos em `app://` | Não há resolução de caminho para atacar | Sanear o caminho recebido |
| 6 | `JdbcClient` + Flyway | SQL visível, bom para aprender, sem camada extra | JPA/Hibernate: dialeto SQLite de terceiros e mais complexidade |
| 7 | Filtro próprio em vez de Spring Security | Uma regra única e curta, testada com HTTP real | Spring Security, se surgirem usuários ou papéis |
| 8 | TypeScript 6.0 | `typescript-eslint` 8.79 exige `<6.1` | TypeScript 7.1 sem lint com tipos |
| 9 | JDK em `.tools/` | Não toca nos Javas 20 e 21 do computador | Instalar globalmente |
| 10 | Git CLI no MVP | Mesmo comportamento que o usuário vê; endurecida conforme [SECURITY.md](SECURITY.md) | JGit: não exige Git instalado, mas difere em filtros e configuração |
| 11 | axe no Playwright | `eslint-plugin-jsx-a11y` não suporta ESLint 10; axe avalia a tela real | Voltar ao ESLint 9 |
| 12 | Skills copiadas em commit fixado | Revisáveis no Git e sem mudança silenciosa | Plugins com atualização pelo marketplace |
| 13 | Três colunas, âmbar, Hanken Grotesk | Escolha do autor entre três direções; a fonte Geist foi trocada por ser apontada como genérica pelo Impeccable | Árvore única; barra superior |
| 14 | Sem hooks, subagents ou MCP no projeto | Nenhum uso concreto ainda | Criar por antecipação |
| 15 | Sem roteador, React Query ou Radix | Duas telas e três consultas não justificam | Adicionar quando houver necessidade |
| 16 | Adicionar projeto individual ou diretório com vários projetos, identificados automaticamente | Atende quem tem um projeto isolado e quem agrupa todos em uma pasta | Pasta autorizada ser sempre um único projeto |
| 17 | Projeto individual também cria uma pasta autorizada, que some com ele | Uma única regra de acesso para tudo | Duas formas de autorização |
| 18 | Projetos encontrados entram após confirmação | O usuário descarta o que não interessa | Entrada automática |
| 19 | Terminal aberto por `cmd /c start` com argumentos fixos e a pasta como diretório de trabalho | O Node não cria janela de console no Windows; assim o nome da pasta nunca é interpretado | Montar o comando com o caminho |
| 20 | Regras de settings.json em tabela gerada da referência oficial (`settings-keys.tsv`) | 265 chaves com escopo e tipo, sem depender de memória | Codificar regras à mão |
| 21 | Estado "não verificado" quando a documentação não define o resultado | Errar com aparência de certeza é pior que não saber | Supor a regra mais provável |
| 22 | `diff` (jsdiff) no frontend | Comparação de linhas testada, sem dependências próprias, BSD-3 | Algoritmo próprio |
| 23 | Editor de texto simples, com revisão obrigatória das diferenças | Edição curta e segura; o editor completo já é a IDE | CodeMirror ou Monaco |
| 24 | Só leitura para arquivo em outra codificação ou com finais de linha misturados | Gravar mudaria linhas que o usuário não tocou | Converter em silêncio |
| 25 | Baixar arquivo por arquivo no commit, sem ZIP | Só o necessário, conferido com o hash do Git, sem risco de bomba de compressão | ZIP do repositório inteiro |
| 26 | Skill em memória até instalar, com impressão digital | O instalado é exatamente o inspecionado; nada de terceiros no disco antes da confirmação | Pasta temporária |
| 27 | Skill com `.claude-plugin` não é importada no MVP | Traz hooks e servidores MCP que a tela ainda não mostra | Importar com aviso |
| 28 | Só remover Skills instaladas pelo aplicativo | As outras podem não ter cópia em lugar nenhum | Remover qualquer uma |
| 29 | Anular todos os filtros do Git, inclusive os do usuário (LFS) | Certeza de que `status` não executa nada | Confiar nos filtros globais: em troca, um arquivo LFS só tocado pode aparecer como pendente |
| 30 | Recusar repositório com `include` na configuração ou com dados fora da pasta autorizada | Não dá para garantir o que seria lido | Consultar mesmo assim |
| 31 | Toda gravação de recursos passa por `ChangeService` | Uma só implementação de prévia, tudo-ou-nada, desfazer e registro | Cada módulo com a sua |
| 32 | Versões guardadas são cifradas, com chave protegida pelo Windows | `settings.json` e `.mcp.json` podem ter credenciais | Não guardar versões desses arquivos |
| 33 | Skill deixa de aparecer por renomeação de pasta; `SKILL.md` é gravado por último e apagado primeiro | Mesmo efeito para o Claude Code, com um só mecanismo | Manter dois caminhos de gravação |
| 34 | JSON e YAML editados no trecho, não reescritos | Preserva ordem, comentários e propriedades desconhecidas | Ler e gravar o objeto inteiro |
| 35 | Permissão de alterar `~/.claude` separada da de ler | O efeito vale para todos os projetos | Uma permissão só |
| 36 | Não integrar o skills.sh | A API oficial exige identidade da Vercel e o site bloqueia `/api/` a robôs | Usar a busca não documentada |
| 37 | `overrides` para `tar`, `minimatch` e `semver` no empacotador | Zera 36 alertas; aprovado com instalação, duas atualizações e fuses | Esperar o `electron-builder` 27, ainda alfa |
| 38 | Diferenças calculadas na interface a partir das duas versões do arquivo | Um só componente de comparação e nenhum `git diff` com texto, que poderia acionar programas | Mostrar a saída de `git diff -p` |
| 39 | Histórico local sem vigiar o disco: compara quando a tela é aberta | Sem processo em segundo plano; a data é a da percepção, e a tela diz | Observador de arquivos |
| 40 | Mudança feita pelo aplicativo não gera registro local | Ela já é uma operação; sem duplicidade | Mostrar as duas |
| 41 | MCP pessoal e local só pelo `claude mcp` | `~/.claude.json` tem dados da conta e é gravado pelo Claude Code; editar por fora arrisca perder informações | Editar o arquivo |
| 42 | Só o executável `claude.exe`, nunca o `claude.cmd` | O `.cmd` exige shell, que interpretaria os argumentos. Sem o executável, a tela mostra o comando para copiar | Rodar com shell |
| 43 | Conflito de permissão só quando é certo: regra idêntica ou ferramenta inteira | Prever se um comando seria permitido tem exceções demais | Simular a decisão |
| 44 | Credencial nova em hook ou MCP é recusada; a que já existe é mantida e apontada | Não piora o arquivo e não quebra o que funciona | Aceitar com aviso |
| 45 | Política do registro lida com `reg.exe` no processo principal | O Java não lê o registro; evita dependência nativa | JNA |
| 46 | Recursos de pastas acima do projeto são só leitura | Gravar neles afetaria outros projetos | Permitir a edição |
| 47 | Template em um JSON único, lido por pessoas | Dá para conferir antes de compartilhar e não traz o risco de caminhos de um ZIP | ZIP |
| 48 | Hooks e permissões são levados um a um | Somam ao que o destino tem, sem trocar listas inteiras | Copiar o `settings.json` |
| 49 | Em conflito, manter o que existe; o backend recusa substituir sem pedido explícito | O usuário não perde nada por distração, nem se o projeto mudar entre a tela e a confirmação | Substituir por padrão |
| 50 | Só textos em templates | Quem recebe precisa conseguir ler tudo | Binários em Base64 |
| 51 | GitHub App do próprio usuário, por *device flow* | Permissões só de leitura e por repositório, sem segredo no aplicativo | OAuth App, cujo acesso a privados inclui escrita; token pessoal colado |
| 52 | O token fica no processo principal e vai ao backend só no cabeçalho das rotas que consultam o GitHub | A interface, o banco e os logs nunca o veem | Entregar o token ao backend na abertura |
| 53 | Todas as listas do GitHub no mesmo formato (`Entry`) | Seis consultas, uma só tela | Um tipo e uma tela para cada |
| 54 | Desconectar apaga o acesso local; revogar é feito no GitHub | Revogar pela API exige o segredo do App | Guardar o segredo |
| 55 | Sem renovação automática das listas | O limite de consultas é do usuário | Consultar de tempos em tempos |
| 56 | Ampliação de permissões verificada em `ChangeService`, por `WideningCheck` | Vale para toda gravação, inclusive desfazer e restaurar; antes, cada módulo precisava lembrar | Cada módulo calcular a sua |
| 57 | Na dúvida, dizer que amplia, como em `autoMode` ou um modo definido no projeto | O custo é um clique; o engano contrário é silencioso | Avisar só quando é certo |
| 58 | Operação registrada como pendente antes do primeiro arquivo; a abertura seguinte volta ao que era | Sem isso, uma queda deixava arquivos trocados sem os originais. Voltar é mais seguro que terminar sem o usuário | Terminar a gravação; perguntar na abertura |
| 59 | A configuração pessoal, ou uma pasta cujo `.claude` é ela, não pode ser projeto | Seria lida e gravada sem as permissões próprias | Aceitar e aplicar as duas regras |
| 60 | Recusar valor oculto quando o endereço ou o programa muda | O segredo iria para outro destino sem ninguém ver | Avisar e continuar |
| 61 | Recusar repositório com qualquer `alternates` | O Git leria objetos fora da pasta autorizada, e o caminho tem formas demais para conferir | Conferir cada caminho |
