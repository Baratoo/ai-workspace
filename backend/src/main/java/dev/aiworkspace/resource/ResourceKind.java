package dev.aiworkspace.resource;

/** Recursos do Claude Code que são arquivos Markdown, com cabeçalho opcional. */
public enum ResourceKind {
    /** Pasta com SKILL.md e arquivos auxiliares. */
    SKILL("skills", "Skill"),
    AGENT("agents", "subagent"),
    RULE("rules", "rule"),
    /** Formato antigo, só para leitura e remoção; Skills substituem comandos. */
    COMMAND("commands", "comando");

    private final String folder;
    private final String label;

    ResourceKind(String folder, String label) {
        this.folder = folder;
        this.label = label;
    }

    String folder() {
        return folder;
    }

    public String label() {
        return label;
    }

    /** Prefixo dos tipos de operação na linha do tempo. */
    String type(String action) {
        return name().toLowerCase(java.util.Locale.ROOT) + "." + action;
    }
}
