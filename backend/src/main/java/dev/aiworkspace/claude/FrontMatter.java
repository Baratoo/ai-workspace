package dev.aiworkspace.claude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** Cabeçalho YAML de Skills, subagents e rules. Só tipos básicos são criados. */
public record FrontMatter(Map<?, ?> fields, String body, boolean valid) {

    /**
     * O Claude Code aceita espaços e linhas vazias depois dos traços; ler menos esconderia campos.
     */
    private static final Pattern OPENING =
            Pattern.compile(
                    "^---[\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]*\\n");

    /** Tamanho da abertura do cabeçalho, com a quebra de linha; zero se não há cabeçalho. */
    static int openingLength(String text) {
        var opening = OPENING.matcher(text);
        return opening.find() ? opening.end() : 0;
    }

    public static FrontMatter parse(String text) {
        var normalized =
                (text.startsWith("\uFEFF") ? text.substring(1) : text).replace("\r\n", "\n");
        var start = openingLength(normalized);
        if (start == 0) {
            // Traços depois de linhas vazias parecem cabeçalho a quem lê, mas não são garantidos.
            var first = normalized.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
            return new FrontMatter(Map.of(), normalized, !first.strip().equals("---"));
        }
        var end = normalized.indexOf("\n---", start - 1);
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
                            .load(normalized.substring(start, Math.max(start, end + 1)));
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
