package dev.aiworkspace.template;

import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.config.ConfigItems;
import dev.aiworkspace.resource.ResourceFile;
import dev.aiworkspace.resource.ResourceKind;
import dev.aiworkspace.resource.ResourceRef;
import dev.aiworkspace.resource.ResourceService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Redactor;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.template.EnvironmentItem.Kind;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Conferência e conversão das peças. Vale igual para o que sai de um projeto e o que é importado.
 */
@Component
class ItemCodec {

    static final Set<String> INSTRUCTIONS = Set.of("CLAUDE.md", ".claude/CLAUDE.md");

    private static final JsonMapper JSON = JsonMapper.shared();

    private final ConfigItems config;

    ItemCodec(ConfigItems config) {
        this.config = config;
    }

    void requireValid(EnvironmentItem item) {
        if (!item.kind().isFile()) {
            requireFields(item);
            config.requireValid(type(item.kind()), item.key(), item.content());
            return;
        }
        var files = files(item);
        if (item.kind() == Kind.INSTRUCTIONS) {
            if (!INSTRUCTIONS.contains(item.key())
                    || files.size() != 1
                    || !files.getFirst().path().equals("CLAUDE.md")) {
                throw invalid(item);
            }
        } else {
            ResourceService.requireInstallable(ref(item, null), files);
        }
        for (var file : files) {
            if (file.content().length > TextDocument.MAX_BYTES) {
                throw ApiException.rejected("TOO_LARGE", file.path() + " passa de 512 KB.");
            }
            var lines = Redactor.secretLines(file.text());
            if (!lines.isEmpty()) {
                throw ApiException.rejected(
                        "HAS_SECRET",
                        "Parece ter uma credencial em "
                                + file.path()
                                + ", linha "
                                + lines.getFirst()
                                + ".");
            }
        }
    }

    /** Um campo a mais seria gravado ou exportado sem ninguém ter conferido. */
    private static void requireFields(EnvironmentItem item) {
        var expected =
                switch (item.kind()) {
                    case HOOK -> Set.of("event", "matcher", "handler");
                    case PERMISSION -> Set.of("list", "rule");
                    default -> null;
                };
        if (expected != null
                && !item.content().propertyNames().stream()
                        .collect(Collectors.toSet())
                        .equals(expected)) {
            throw invalid(item);
        }
    }

    static List<ResourceFile> files(EnvironmentItem item) {
        var files = item.content().path("files");
        if (!files.isObject()
                || files.isEmpty()
                || item.content().size() != 1
                || files.valueStream().anyMatch(text -> !text.isString())) {
            throw invalid(item);
        }
        return files.properties().stream()
                .map(file ->
                        new ResourceFile(
                                file.getKey(),
                                file.getValue().asString().getBytes(StandardCharsets.UTF_8)))
                .toList();
    }

    /** Só texto: um binário não pode ser lido por quem recebe o template. */
    static ObjectNode content(List<ResourceFile> files) {
        var content = JSON.createObjectNode();
        var texts = content.putObject("files");
        for (var file : files) {
            var text = file.text();
            if (!file.isText()
                    || !Arrays.equals(text.getBytes(StandardCharsets.UTF_8), file.content())) {
                throw ApiException.rejected(
                        "NOT_TEXT",
                        file.path() + " não é um texto em UTF-8 e não pode ser levado.");
            }
            texts.put(file.path(), text);
        }
        return content;
    }

    /** Fim de linha e BOM variam conforme o Git e o editor; não são uma diferença. */
    static boolean same(EnvironmentItem.Kind kind, JsonNode a, JsonNode b) {
        return kind.isFile() ? normalized(a).equals(normalized(b)) : a.equals(b);
    }

    private static JsonNode normalized(JsonNode content) {
        var result = JSON.createObjectNode();
        for (var file : content.path("files").properties()) {
            var text = file.getValue().asString("").replace("\r\n", "\n");
            result.put(file.getKey(), text.startsWith("\uFEFF") ? text.substring(1) : text);
        }
        return result;
    }

    /** O que distingue a peça na lista; nulo quando o nome já basta. */
    static String detail(EnvironmentItem item) {
        if (item == null) {
            return null;
        }
        if (item.kind().isFile()) {
            var count = item.content().path("files").size();
            return count > 1 ? count + " arquivos" : null;
        }
        return ConfigItems.detail(type(item.kind()), item.content());
    }

    static ResourceRef ref(EnvironmentItem item, String projectId) {
        return new ResourceRef(
                ResourceKind.valueOf(item.kind().name()), Scope.PROJECT, projectId, item.key());
    }

    static ConfigItems.Type type(Kind kind) {
        return ConfigItems.Type.valueOf(kind.name());
    }

    static ApiException invalid(EnvironmentItem item) {
        return ApiException.rejected("INVALID_ITEM", "Item inválido: " + item.key() + ".");
    }
}
