package dev.aiworkspace.template;

import tools.jackson.databind.JsonNode;

/**
 * Uma peça do ambiente do Claude Code, com o conteúdo pronto para levar a outro projeto.
 *
 * @param key identifica a peça dentro do tipo: a mesma chave em dois lugares é "a mesma coisa"
 * @param content em arquivos, {@code {"files": {caminho: texto}}}; nos demais, o trecho do JSON
 */
public record EnvironmentItem(Kind kind, String key, JsonNode content) {

    public enum Kind {
        INSTRUCTIONS,
        RULE,
        SKILL,
        AGENT,
        HOOK,
        PERMISSION,
        SETTING,
        MCP;

        public boolean isFile() {
            return ordinal() <= AGENT.ordinal();
        }
    }

    public String id() {
        return kind + ":" + key;
    }
}
