---
paths:
  - 'backend/**'
---

# Backend

- Pacote por domínio, classes sem `public` até outro pacote precisar. Injeção por construtor.
- Persistência com `JdbcClient` e SQL explícito; nada de JPA. Mudança de esquema só com nova migração Flyway; nunca edite uma já aplicada.
- Erros esperados estendem `ErrorResponseException` com `code` estável e mensagem segura em português.
- Texto vira caminho de disco somente em `AuthorizedPathResolver`.
- Configuração do Claude Code: regra de precedência só com fonte oficial em `docs/RESEARCH.md`; sem fonte, `UNVERIFIED`. Texto exibido passa pelo `Redactor`.
- Gravar recurso do usuário só por `ChangeService`: monte um `Draft` e devolva a prévia. Nada de `Files.write` em projeto.
- JSON do usuário: altere com `JsonText`; cabeçalho YAML, com `FrontMatterEditor`.
- Encerrar processo filho: só com ele vivo (`GitRunner.stop`). Git só por `GitRunner`, com teste hostil para comando novo.
- Rota nova usada pela interface precisa entrar em `INTERFACE_ROUTES` (`desktop/src/main/app-protocol.ts`), com teste.
- Testes de API estendem `BackendTest` (servidor e SQLite reais). Mockito só para o que não dá para usar de verdade.
