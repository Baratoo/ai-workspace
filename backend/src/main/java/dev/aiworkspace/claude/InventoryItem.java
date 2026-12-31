package dev.aiworkspace.claude;

import java.util.List;

/**
 * Uma configuração encontrada e o que acontece com ela.
 *
 * @param values conteúdo já sem segredos, pronto para exibir
 * @param note motivo do estado, quando não é óbvio
 */
public record InventoryItem(
        Kind kind,
        String name,
        Scope scope,
        String file,
        Status status,
        List<String> values,
        String note) {

    public enum Kind {
        INSTRUCTIONS,
        RULE,
        SETTING,
        HOOK,
        SKILL,
        COMMAND,
        AGENT,
        MCP,
        PLUGIN,
        OUTPUT_STYLE,
        WORKFLOW
    }

    public enum Status {
        /** Vale sozinha. */
        ACTIVE,
        /** Vale junto com as de outros escopos. */
        COMBINED,
        /** Outro escopo venceu. */
        OVERRIDDEN,
        /** Não vale neste escopo ou foi desligada. */
        IGNORED,
        /** A documentação não permite afirmar. */
        UNVERIFIED
    }

    InventoryItem with(Status newStatus, String newNote) {
        return new InventoryItem(kind, name, scope, file, newStatus, values, newNote);
    }
}
