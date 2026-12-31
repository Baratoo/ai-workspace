package dev.aiworkspace.resource;

import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.config.SettingsService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Aponta o que uma Skill pode fazer além de dar instruções. Só lê; nada é executado.
 *
 * <p>Serve para dirigir a leitura do usuário. A ausência de avisos não prova que a Skill é segura.
 */
public final class ResourceInspector {

    public enum Level {
        /** Impede a instalação. */
        BLOCKING,
        /** Pode executar algo ou reduzir confirmações. */
        ATTENTION,
        INFO
    }

    public record Finding(Level level, String code, String title, List<String> items) {}

    private static final Set<String> SCRIPT_EXTENSIONS =
            Set.of(
                    "sh", "bash", "zsh", "ps1", "psm1", "bat", "cmd", "vbs", "py", "js", "mjs",
                    "cjs", "ts", "rb", "pl", "php", "lua", "exe", "dll", "com", "msi", "scr", "jar",
                    "so", "dylib", "wasm", "lnk", "reg", "hta");

    private static final Set<String> MEDIA_EXTENSIONS =
            Set.of(
                    "png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "pdf", "woff", "woff2",
                    "ttf", "otf", "mp3", "mp4", "webm");

    /** {@code !`cmd`} só roda no início da linha ou depois de espaço. */
    private static final Pattern INLINE_COMMAND =
            Pattern.compile("(?m)(?:^|(?<=\\s))!`([^`\\n]+)`");

    private static final Pattern BLOCK_COMMAND =
            Pattern.compile("(?ms)^[ \\t]*`{3,}![^\\n]*\\n(.*?)(?:^[ \\t]*`{3,}|\\z)");

    private static final Pattern HOST = Pattern.compile("(?i)\\bhttps?://([a-z0-9.-]+)");

    private static final Pattern TOOL = Pattern.compile("[^\\s,(]+(?:\\([^)]*\\))?");

    private ResourceInspector() {}

    static List<Finding> inspect(List<ResourceFile> files, String entry) {
        var findings = new ArrayList<Finding>();
        var plugin =
                paths(
                        files,
                        file -> file.path().toLowerCase(Locale.ROOT).startsWith(".claude-plugin/"));
        add(
                findings,
                Level.BLOCKING,
                "PLUGIN",
                "É também um plugin: pode trazer hooks, subagents e servidores MCP",
                plugin);
        var hidden = paths(files, file -> file.isText() && hasHiddenText(file.text()));
        files.stream()
                .filter(file -> file.path().equals(entry))
                .findFirst()
                .ifPresent(file -> inspectHeader(findings, file.text()));
        add(
                findings,
                Level.ATTENTION,
                "LOAD_COMMANDS",
                "Comandos que rodam sozinhos quando a Skill é carregada",
                loadCommands(files));
        add(
                findings,
                Level.ATTENTION,
                "SCRIPTS",
                "Scripts e programas que o Claude pode executar",
                paths(files, ResourceInspector::isScript));
        add(
                findings,
                Level.ATTENTION,
                "BINARIES",
                "Arquivos binários, que não podem ser lidos aqui",
                paths(
                        files,
                        file ->
                                !file.isText()
                                        && !isScript(file)
                                        && !MEDIA_EXTENSIONS.contains(extension(file))));
        add(
                findings,
                Level.ATTENTION,
                "HIDDEN_TEXT",
                "Caracteres invisíveis, que podem esconder instruções",
                hidden);
        add(findings, Level.INFO, "HOSTS", "Endereços externos citados", hosts(files));
        if (files.stream().noneMatch(ResourceInspector::isLicense)
                && files.stream()
                        .filter(file -> file.path().equals(entry))
                        .noneMatch(file -> FrontMatter.parse(file.text()).has("license"))) {
            findings.add(
                    new Finding(
                            Level.INFO,
                            "NO_LICENSE",
                            "Nenhuma licença na pasta da Skill",
                            List.of()));
        }
        return findings;
    }

    private static void inspectHeader(List<Finding> findings, String text) {
        var header = FrontMatter.parse(text);
        if (!header.valid()) {
            findings.add(
                    new Finding(
                            Level.ATTENTION,
                            "INVALID_HEADER",
                            "O cabeçalho YAML é inválido e não pôde ser inspecionado",
                            List.of()));
        }
        add(
                findings,
                Level.ATTENTION,
                "HOOKS",
                "Hooks: comandos disparados por eventos enquanto a Skill está ativa",
                hooks(header));
        add(
                findings,
                Level.ATTENTION,
                "ALLOWED_TOOLS",
                "Ferramentas liberadas sem pedir confirmação",
                tools(header));
        // Só subagents usam estes dois campos; em uma Skill não têm efeito, mas merecem leitura.
        var mode = header.text("permissionMode");
        if (SettingsService.modeLevel(mode) > SettingsService.modeLevel(null)) {
            findings.add(
                    new Finding(
                            Level.ATTENTION,
                            "PERMISSION_MODE",
                            "Modo que pede menos confirmações",
                            List.of(mode)));
        }
        add(
                findings,
                Level.ATTENTION,
                "MCP_SERVERS",
                "Servidores MCP que inicia ou usa",
                servers(header));
        if ("fork".equals(header.text("context"))) {
            findings.add(new Finding(Level.INFO, "FORK", "Roda em um subagent", List.of()));
        }
    }

    static List<String> tools(FrontMatter header) {
        if (header.fields().get("allowed-tools") instanceof List<?>) {
            return header.list("allowed-tools", ",");
        }
        var text = header.text("allowed-tools");
        return text == null ? List.of() : TOOL.matcher(text).results().map(m -> m.group()).toList();
    }

    /** Nome, com o comando ou endereço quando o servidor é definido no próprio arquivo. */
    static List<String> servers(FrontMatter header) {
        var result = new ArrayList<String>();
        var value = header.fields().get("mcpServers");
        for (var item : value instanceof List<?> items ? items : Arrays.asList(value)) {
            if (item instanceof Map<?, ?> map) {
                map.forEach((name, server) -> {
                    var details = new ArrayList<String>();
                    collect(server, details);
                    result.add(name + (details.isEmpty() ? "" : ": " + String.join(" ", details)));
                });
            } else if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }

    static List<String> hooks(FrontMatter header) {
        var value = header.fields().get("hooks");
        if (!(value instanceof Map<?, ?> events)) {
            return value == null ? List.of() : List.of("formato não reconhecido");
        }
        var result = new ArrayList<String>();
        events.forEach((event, groups) -> {
            var commands = new ArrayList<String>();
            collect(groups, commands);
            if (commands.isEmpty()) {
                result.add(event + ": formato não reconhecido");
            }
            commands.forEach(command -> result.add(event + ": " + command));
        });
        return result;
    }

    /** Procura {@code command}, {@code args}, {@code url} e {@code prompt} em qualquer nível. */
    private static void collect(Object node, List<String> commands) {
        if (node instanceof List<?> items) {
            items.forEach(item -> collect(item, commands));
        } else if (node instanceof Map<?, ?> map) {
            for (var key : List.of("command", "url", "prompt", "tool")) {
                if (map.get(key) != null) {
                    commands.add(String.valueOf(map.get(key)));
                }
            }
            if (map.get("args") instanceof List<?> args) {
                args.forEach(argument -> commands.add(String.valueOf(argument)));
            }
            map.values().forEach(child -> collect(child, commands));
        }
    }

    private static List<String> loadCommands(List<ResourceFile> files) {
        var commands = new ArrayList<String>();
        for (var file : files) {
            if (!file.isText() || !extension(file).equals("md")) {
                continue;
            }
            var body = file.text().replace("\r\n", "\n");
            INLINE_COMMAND.matcher(body).results().forEach(match -> commands.add(match.group(1)));
            BLOCK_COMMAND
                    .matcher(body)
                    .results()
                    .flatMap(match -> match.group(1).lines())
                    .filter(line -> !line.isBlank())
                    .forEach(line -> commands.add(line.strip()));
        }
        return commands;
    }

    private static List<String> hosts(List<ResourceFile> files) {
        var hosts = new LinkedHashSet<String>();
        files.stream()
                .filter(ResourceFile::isText)
                .forEach(file ->
                        HOST.matcher(file.text())
                                .results()
                                .forEach(match ->
                                        hosts.add(match.group(1).toLowerCase(Locale.ROOT))));
        return List.copyOf(hosts);
    }

    /** Largura zero, controle de direção e "tags" Unicode; não aparecem em nenhum editor comum. */
    private static boolean hasHiddenText(String text) {
        var start = text.startsWith("\uFEFF") ? 1 : 0; // BOM no início é legítimo
        return text.substring(start)
                .codePoints()
                .anyMatch(c ->
                        c == 0x200B
                                || c == 0x2060
                                || c == 0xFEFF
                                || (c >= 0x202A && c <= 0x202E)
                                || (c >= 0x2066 && c <= 0x2069)
                                || (c >= 0xE0000 && c <= 0xE007F));
    }

    private static boolean isScript(ResourceFile file) {
        return SCRIPT_EXTENSIONS.contains(extension(file))
                || (file.content().length > 1
                        && file.content()[0] == '#'
                        && file.content()[1] == '!');
    }

    private static boolean isLicense(ResourceFile file) {
        return file.path().toUpperCase(Locale.ROOT).matches("LICEN[CS]E(\\..*)?|COPYING(\\..*)?");
    }

    private static String extension(ResourceFile file) {
        return file.path().substring(file.path().lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private static List<String> paths(
            List<ResourceFile> files, java.util.function.Predicate<ResourceFile> filter) {
        return files.stream().filter(filter).map(ResourceFile::path).toList();
    }

    private static void add(
            List<Finding> findings, Level level, String code, String title, List<String> items) {
        if (!items.isEmpty()) {
            findings.add(new Finding(level, code, title, items));
        }
    }
}
