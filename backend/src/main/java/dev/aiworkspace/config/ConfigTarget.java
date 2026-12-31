package dev.aiworkspace.config;

import dev.aiworkspace.claude.Scope;

/** Arquivo de configuração de um escopo. {@code projectId} é nulo no escopo pessoal. */
public record ConfigTarget(Scope scope, String projectId) {

    String settingsPath() {
        return switch (scope) {
            case PROJECT -> ".claude/settings.json";
            case LOCAL -> ".claude/settings.local.json";
            case USER -> "settings.json";
            case MANAGED -> "managed-settings.json";
        };
    }

    /** Como aparece para o usuário. */
    String settingsLabel() {
        return scope == Scope.USER ? "~/.claude/settings.json" : settingsPath();
    }
}
