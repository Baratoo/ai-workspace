---
paths:
  - 'desktop/**'
  - 'scripts/**'
---

# Desktop

- `contextIsolation`, `sandbox`, fuses e CSP não podem ser enfraquecidos, nem no desenvolvimento.
- Canal IPC novo: declarar em `bridge.ts`, registrar com `handle()` (valida a origem) e receber dados mínimos. Nunca um canal genérico de comando ou caminho.
- O token e a porta do backend não saem de `backend.ts`.
- Processos: argumentos em lista, sem shell. Caminhos podem ter espaço.
- Mudou ciclo de vida, protocolo ou empacotamento: rode `pnpm test:e2e` e `pnpm verify:package`.
