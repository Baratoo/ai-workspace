package dev.aiworkspace.resource;

import dev.aiworkspace.claude.Scope;

/**
 * Endereço de um recurso.
 *
 * @param projectId nulo no escopo pessoal e no da organização
 * @param path nome da pasta da Skill, ou caminho do arquivo {@code .md} dentro da pasta do tipo
 */
public record ResourceRef(ResourceKind kind, Scope scope, String projectId, String path) {

    /** Caminho dentro da raiz do escopo. */
    public String location() {
        return folder(kind, scope) + path;
    }

    static String folder(ResourceKind kind, Scope scope) {
        return (scope == Scope.USER ? "" : ".claude/") + kind.folder() + "/";
    }

    /** O arquivo com o cabeçalho, relativo ao recurso. */
    String entry() {
        return kind == ResourceKind.SKILL ? "SKILL.md" : path.substring(path.lastIndexOf('/') + 1);
    }

    /** Caminho, na raiz, de um arquivo do recurso. */
    String locationOf(String file) {
        return kind == ResourceKind.SKILL ? location() + "/" + file : location();
    }

    /** Nome sem extensão, para exibir quando o cabeçalho não traz um. */
    String displayName() {
        return path.endsWith(".md") && kind != ResourceKind.SKILL
                ? path.substring(0, path.length() - 3)
                : path;
    }

    ResourceRef at(Scope newScope, String newProjectId) {
        return new ResourceRef(kind, newScope, newProjectId, path);
    }
}
