package dev.aiworkspace.claude;

import dev.aiworkspace.shared.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

/** Altera um campo do cabeçalho YAML sem reescrever os outros, nem os comentários. */
public final class FrontMatterEditor {

    private FrontMatterEditor() {}

    /** Valor nulo remove o campo. As linhas do texto terminam em {@code \n}. */
    public static String set(String text, String key, Object value) {
        var before = FrontMatter.parse(text);
        if (!before.valid() || !key.matches("[A-Za-z][A-Za-z0-9_-]*")) {
            throw invalid();
        }
        var opening = FrontMatter.openingLength(text);
        var hasHeader = opening > 0;
        if (!hasHeader && value == null) {
            return text;
        }
        var end = hasHeader ? text.indexOf("\n---", opening - 1) + 1 : 0;
        var header = hasHeader ? text.substring(opening, end) : "";
        var rest = hasHeader ? text.substring(end) : "---\n" + text;
        var result =
                (hasHeader ? text.substring(0, opening) : "---\n")
                        + replace(header, key, value)
                        + rest;

        var after = FrontMatter.parse(result);
        var expected = new java.util.LinkedHashMap<Object, Object>(before.fields());
        if (value == null) {
            expected.remove(key);
        } else {
            expected.put(key, value);
        }
        // Se o cabeçalho usa um estilo que esta edição não entende, é melhor recusar que corromper.
        if (!after.valid()
                || !Objects.equals(after.fields(), expected)
                || !after.body().equals(before.body())) {
            throw invalid();
        }
        return result;
    }

    private static String replace(String header, String key, Object value) {
        var lines = new ArrayList<>(List.of(header.split("\n", -1)));
        if (lines.getLast().isEmpty()) {
            lines.removeLast();
        }
        var start = -1;
        for (var index = 0; index < lines.size(); index++) {
            if (lines.get(index).startsWith(key + ":")) {
                start = index;
                break;
            }
        }
        var rendered = value == null ? List.<String>of() : render(key, value);
        if (start < 0) {
            lines.addAll(rendered);
        } else {
            var stop = start + 1;
            while (stop < lines.size() && continues(lines.get(stop))) {
                stop++;
            }
            while (stop > start + 1 && lines.get(stop - 1).isBlank()) {
                stop--; // a linha em branco separa do próximo campo
            }
            lines.subList(start, stop).clear();
            lines.addAll(start, rendered);
        }
        return lines.isEmpty() ? "" : String.join("\n", lines) + "\n";
    }

    /** Linha recuada, vazia ou item de lista na primeira coluna pertence ao campo anterior. */
    private static boolean continues(String line) {
        return line.isBlank()
                || line.startsWith(" ")
                || line.startsWith("\t")
                || line.startsWith("- ")
                || line.equals("-");
    }

    private static List<String> render(String key, Object value) {
        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setWidth(10_000);
        options.setSplitLines(false);
        options.setIndicatorIndent(2);
        options.setIndentWithIndicator(true);
        return new Yaml(options).dump(Map.of(key, value)).stripTrailing().lines().toList();
    }

    private static ApiException invalid() {
        return ApiException.rejected(
                "INVALID_HEADER",
                "O cabeçalho usa um formato que não dá para editar por campos. Edite pelo texto.");
    }
}
