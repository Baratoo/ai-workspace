# Changelog

Formato baseado em [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/).

## [0.6.0]

Ainda não publicada.

### Adicionado

- Se o aplicativo cair no meio de uma mudança com vários arquivos, a abertura seguinte volta ao que era. A linha do tempo mostra a operação como interrompida.
- Importar, atualizar, copiar, restaurar e desfazer também pedem o aceite próprio quando ampliam permissões.
- Avisos para subagents que mudam o modo de permissão ou iniciam servidores MCP, e para ajustes e servidores que rodam comandos.

### Segurança

- Correções de uma revisão independente: ver a decisão 56 em diante em `docs/DECISIONS.md`.
- A pasta da configuração pessoal, ou a que a contém, como a pasta do usuário, não pode ser um projeto.
- Um valor oculto não acompanha a troca de endereço ou de programa de um servidor MCP ou hook.
- Valores sob `env` e `headers` ficam ocultos em qualquer nível dos ajustes.
- Repositórios Git com `alternates` ou nomes de configuração ilegíveis são recusados.

### Corrigido

- Um projeto com problema não impede mais a linha do tempo dos outros.
- Textos muito longos não prendem mais a busca por credenciais.
- Uma falha passageira ao ler a conta do GitHub ou a chave local não apaga mais o que estava guardado.

## [0.5.0]

Ainda não publicada.

### Adicionado

- Conta do GitHub conectada por código no navegador, com um GitHub App do próprio usuário e permissões só de leitura. O acesso fica cifrado neste computador e é renovado sozinho.
- Repositórios, Pull Requests com verificações, issues, commits, branches, releases e execuções do Actions, com páginas e o limite de consultas à vista.
- Aba GitHub em cada projeto, ligada pelo endereço remoto do Git. Repositórios públicos funcionam sem conta.
- Importar e atualizar Skills de repositórios privados, e procurar dentro dos arquivos `SKILL.md`.

## [0.4.0]

Ainda não publicada.

### Adicionado

- Templates na Biblioteca: guardar instruções, rules, Skills, subagents, hooks, permissões, ajustes e servidores MCP de um projeto, ou começar vazio.
- Aplicar um template com a situação de cada item (novo, igual ou diferente). O que já existe só muda se for marcado, e tudo pode ser desfeito de uma vez.
- Comparar o ambiente de dois projetos e levar itens de um para o outro.
- Exportar e importar templates em um arquivo JSON, sem credenciais.

### Corrigido

- Uma revisão longa não rolava só com o teclado.

## [0.3.0]

Ainda não publicada.

### Adicionado

- Criar, editar, importar, copiar, exportar e remover subagents e rules, no projeto, no pessoal e pela Biblioteca.
- Hooks: criar, editar, copiar e remover nos cinco tipos oficiais, com aviso de comandos perigosos e de hooks repetidos. O aplicativo nunca os executa.
- Ajustes e permissões: editar as chaves da referência oficial, ver as regras por ordem e arquivo e restaurar versões.
- Servidores MCP do projeto: adicionar, editar, copiar e remover, com segredos só por variável de ambiente. Os pessoais e locais passam pelo comando oficial do Claude Code.
- Diagnóstico de MCP: programas e variáveis ausentes, e teste de conexão com confirmação.
- O resumo inclui plugins, estilos de saída, workflows, recursos de pastas acima do projeto e a política do registro do Windows.

### Corrigido

- Revisar logo após digitar em um campo podia perder a última edição.

## [0.2.0]

Ainda não publicada.

### Adicionado

- Biblioteca com as Skills de todos os projetos: cópias, versões diferentes e categorias.
- Criar, editar por campos ou texto, copiar, exportar e remover Skills, no projeto ou no escopo pessoal.
- Atualização de Skills importadas, com as diferenças da origem e as suas.
- Fontes de Skills: repositórios guardados, pesquisa no GitHub e importação de pasta local.
- Revisão das diferenças antes de gravar qualquer recurso, com desfazer.
- Escolha do tema e botão de voltar.
- Git de cada projeto: commits, diferenças, comparação, branches, remotos, envio pendente e histórico de um arquivo.
- Linha do tempo com a evolução do ambiente de IA de todos os projetos, inclusive do que não está no Git, com filtros e desfazer.

### Alterado

- As versões guardadas pelo aplicativo passam a ser cifradas.
- Configurações, instruções e Skills ficam juntas na aba Claude Code; o diagnóstico foi para Ajustes.

## [0.1.0] - 31/12/2026

Ainda não publicada.

### Adicionado

- Projetos individuais ou encontrados automaticamente em um diretório, com tecnologias identificadas.
- Abrir o projeto no Explorador, PowerShell, VS Code ou IntelliJ.
- Inventário das configurações do Claude Code, com escopo, precedência e segredos ocultos.
- Edição do CLAUDE.md com revisão das diferenças, aviso de mudança externa e histórico para restaurar.
- Skills e comandos de todos os escopos, com arquivos, nomes sobrepostos e inspeção de scripts, hooks e permissões.
- Importação de Skills públicas do GitHub em commit fixado, com inspeção antes de instalar, remoção e restauração.
- Branch e alterações pendentes de cada projeto.

## [0.0.1] - 31/12/2026

### Adicionado

- Janela desktop que inicia, acompanha e encerra o serviço local.
- Autorização de pastas pelo seletor do Windows, navegação pelo conteúdo e remoção do acesso.
- Tela de diagnóstico e acesso aos logs.
- Temas claro e escuro, conforme o sistema.
- Instalador Windows com o Java incluído.
