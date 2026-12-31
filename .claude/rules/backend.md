---
paths:
  - 'backend/**'
---

# Backend

- Pacote por domínio, classes sem `public` até outro pacote precisar. Injeção por construtor.
- Persistência com `JdbcClient` e SQL explícito; nada de JPA. Mudança de esquema só com nova migração Flyway; nunca edite uma já aplicada.
- Erros esperados estendem `ErrorResponseException` com `code` estável e mensagem segura em português.
- Texto vira caminho de disco somente em `AuthorizedPathResolver`.
- Rota nova usada pela interface precisa entrar em `INTERFACE_ROUTES` (`desktop/src/main/app-protocol.ts`), com teste.
- Testes de API estendem `BackendTest` (servidor e SQLite reais). Mockito só para o que não dá para usar de verdade.
