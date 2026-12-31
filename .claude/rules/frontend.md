---
paths:
  - 'frontend/**'
---

# Frontend

- Use os tokens de `docs/DESIGN.md`; nenhuma cor literal em componente.
- Chamadas HTTP só em `src/lib/api.ts`; recursos do sistema só por `window.desktop`.
- Todo dado carregado trata espera, vazio, erro e sucesso.
- Teste comportamento pelo que o usuário vê (`getByRole`), não detalhes internos.
- A CSP proíbe script e estilo embutidos em HTML e qualquer recurso externo.
- Componente do shadcn/ui entra quando for usado, adaptado aos nossos tokens.
