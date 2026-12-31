---
name: finish-session
description: Encerra uma sessão do AI Workspace registrando progresso, decisões, pendências e resultados reais dos testes nos documentos do projeto.
disable-model-invocation: true
---

# Encerrar sessão

1. Veja o que mudou com `git status --short` e `git diff --stat`.
2. Rode as verificações das áreas alteradas (tabela de comandos do `CLAUDE.md`). Registre o resultado real, inclusive falhas e o que não foi executado.
3. Atualize `docs/PROGRESS.md`: situação, última verificação, pendências e um próximo passo específico. Substitua o que ficou velho em vez de acumular histórico.
4. Só se aplicável: `docs/DECISIONS.md` (decisão nova), `docs/ROADMAP.md` (escopo), `docs/SKILLS.md` (skill alterada), `CHANGELOG.md` (mudança visível ao usuário).
5. Resuma para o autor. Não faça commit.
