package dev.aiworkspace.history;

import java.util.List;

/**
 * Uma mudança no ambiente de IA, em termos do Claude Code e não de arquivos.
 *
 * @param details o que mudou por dentro, sem segredos
 * @param files caminhos envolvidos, para abrir as diferenças
 */
public record AiChange(
        Kind kind, Action action, String name, List<String> details, List<String> files) {

    public enum Kind {
        INSTRUCTIONS,
        SKILL,
        AGENT,
        RULE,
        COMMAND,
        HOOK,
        PERMISSION,
        SETTING,
        MCP,
        /** Estilos de saída, workflows e outros arquivos de .claude. */
        OTHER
    }

    public enum Action {
        ADDED,
        MODIFIED,
        REMOVED
    }
}
