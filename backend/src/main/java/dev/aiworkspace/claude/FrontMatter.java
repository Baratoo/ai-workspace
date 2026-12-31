package dev.aiworkspace.claude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** Cabeçalho YAML de Skills, subagents e rules. Só tipos básicos são criados. */
public record FrontMatter(Map<?, ?> fields, String body, boolean valid) {

    public static FrontMatter parse(String text) {
        var normalized = text.replace("\r\n", "\n");
        if (!normalized.startsWith("---\n")) {
            return new FrontMatter(Map.of(), normalized, true);
        }
        var end = normalized.indexOf("\n---", 3);
        if (end < 0) {
            return new FrontMatter(Map.of(), normalized, false);
        }
        var bodyStart = normalized.indexOf('\n', end + 1);
        var body = bodyStart < 0 ? "" : normalized.substring(bodyStart + 1);
        try {
            var options = new LoaderOptions();
            options.setMaxAliasesForCollections(10);
            options.setAllowDuplicateKeys(false);
            var loaded =
                    new Yaml(new SafeConstructor(options))
                            .load(normalized.substring(4, Math.max(4, end + 1)));
            return switch (loaded) {
                case null -> new FrontMatter(Map.of(), body, true);
                case Map<?, ?> map -> new FrontMatter(map, body, true);
                default -> new FrontMatter(Map.of(), body, false);
            };
        } catch (YAMLException | ClassCastException | IllegalArgumentException e) {
            return new FrontMatter(Map.of(), body, false);
        }
    }

    public String text(String field) {
        var value = fields.get(field);
        return value == null || value instanceof Map || value instanceof List
                ? null
                : value.toString().strip();
    }

    public boolean has(String field) {
        return fields.containsKey(field);
    }

    /** Aceita lista YAML ou texto separado por {@code separator}. */
    public List<String> list(String field, String separator) {
        var value = fields.get(field);
        var result = new ArrayList<String>();
        if (value instanceof List<?> items) {
            items.forEach(item -> result.add(String.valueOf(item)));
        } else if (value != null && !(value instanceof Map)) {
            for (var part : value.toString().split(separator)) {
                if (!part.isBlank()) {
                    result.add(part.strip());
                }
            }
        }
        return result;
    }
}
