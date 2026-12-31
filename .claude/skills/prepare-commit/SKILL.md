---
name: prepare-commit
description: Revisa as alterações locais do AI Workspace e sugere commits no padrão Conventional Commits, sem executá-los.
disable-model-invocation: true
---

# Preparar commit

1. Leia `git status --short`, `git diff` e `git diff --staged`, além dos arquivos novos.
2. Procure: segredos, caminhos pessoais, arquivos gerados, código de depuração, mudanças sem relação entre si e documentação que ficou desatualizada.
3. Confirme lint, tipos e testes das áreas alteradas.
4. Apresente problemas primeiro. Depois sugira um ou mais commits com os arquivos de cada um e a mensagem: `tipo(escopo): resumo no imperativo`, em português, até 72 caracteres. Tipos: feat, fix, docs, refactor, test, build, ci, chore. Escopos: backend, frontend, desktop, docs, claude.

Não execute `git add` nem `git commit`. Espere a autorização explícita do autor.
