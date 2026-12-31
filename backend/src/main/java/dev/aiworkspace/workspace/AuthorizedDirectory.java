package dev.aiworkspace.workspace;

import java.time.Instant;

/** Raiz que o usuário escolheu no seletor nativo; {@code path} é sempre o caminho real. */
record AuthorizedDirectory(String id, String path, Instant createdAt) {}
