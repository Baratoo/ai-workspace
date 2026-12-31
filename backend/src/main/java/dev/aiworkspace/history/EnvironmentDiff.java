package dev.aiworkspace.history;

import dev.aiworkspace.git.GitReader.Change;
import dev.aiworkspace.git.GitReader.ChangedFile;
import dev.aiworkspace.history.AiChange.Action;
import dev.aiworkspace.history.AiChange.Kind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Traduz arquivos alterados em mudanças do ambiente de IA. */
final class EnvironmentDiff {

    /** Relativos à raiz do projeto. */
    static final List<String> PATHS =
            List.of("CLAUDE.md", "CLAUDE.local.md", "AGENTS.md", ".mcp.json", ".claude");

    private static final Pattern RESOURCE =
            Pattern.compile("(?:\\.claude/)?(skills|agents|rules|commands)/(.+)");

    private EnvironmentDiff() {}

    /**
     * @param before conteúdo do arquivo antes, ou nulo; só é pedido para arquivos de configuração
     */
    interface Contents {
        byte[] before(ChangedFile file);

        byte[] after(ChangedFile file);
    }

    static boolean isConfiguration(String path) {
        return path.equals(".mcp.json") || path.matches("(?:\\.claude/)?settings[^/]*\\.json");
    }

    /**
     * @param prefix pasta do projeto no repositório; os caminhos exibidos ficam sem ela
     */
    static List<AiChange> describe(List<ChangedFile> files, String prefix, Contents contents) {
        var changes = new ArrayList<AiChange>();
        var resources = new LinkedHashMap<String, List<ChangedFile>>();
        for (var original : files) {
            for (var file : split(original)) {
                var path =
                        file.path().startsWith(prefix)
                                ? file.path().substring(prefix.length())
                                : file.path();
                if (path.equals(".mcp.json")) {
                    changes.addAll(
                            ConfigDiff.mcp(
                                    file.path(), contents.before(file), contents.after(file)));
                } else if (isConfiguration(path)) {
                    changes.addAll(
                            ConfigDiff.settings(
                                    file.path(), contents.before(file), contents.after(file)));
                } else {
                    resources.computeIfAbsent(keyOf(path), key -> new ArrayList<>()).add(file);
                }
            }
        }
        resources.forEach((key, group) -> changes.add(resource(key, group)));
        return changes;
    }

    /** Renomear é remover um recurso e adicionar outro, a não ser dentro da mesma Skill. */
    private static List<ChangedFile> split(ChangedFile file) {
        return file.change() == Change.RENAMED
                ? List.of(
                        new ChangedFile(Change.DELETED, file.oldPath(), null),
                        new ChangedFile(Change.ADDED, file.path(), null))
                : List.of(file);
    }

    /** "SKILL deploy": os arquivos de uma Skill viram uma mudança só. */
    private static String keyOf(String path) {
        var match = RESOURCE.matcher(path);
        if (!match.matches()) {
            return (path.matches("(?:\\.claude/)?(CLAUDE(\\.local)?|AGENTS)\\.md")
                            ? "INSTRUCTIONS "
                            : "OTHER ")
                    + path;
        }
        var name = match.group(2);
        return switch (match.group(1)) {
            case "skills" -> "SKILL " + name.replaceFirst("/.*", "");
            case "agents" -> "AGENT " + name.replaceFirst("\\.md$", "");
            case "rules" -> "RULE " + name.replaceFirst("\\.md$", "");
            default -> "COMMAND " + name.replaceFirst("\\.md$", "").replace('/', ':');
        };
    }

    private static AiChange resource(String key, List<ChangedFile> files) {
        var space = key.indexOf(' ');
        var kind = Kind.valueOf(key.substring(0, space));
        var decisive =
                files.stream()
                        .filter(file -> kind != Kind.SKILL || file.path().endsWith("/SKILL.md"))
                        .map(ChangedFile::change)
                        .distinct()
                        .toList();
        var action =
                decisive.equals(List.of(Change.ADDED))
                        ? Action.ADDED
                        : decisive.equals(List.of(Change.DELETED))
                                ? Action.REMOVED
                                : Action.MODIFIED;
        var paths = new TreeSet<>(files.stream().map(ChangedFile::path).toList());
        return new AiChange(
                kind,
                action,
                key.substring(space + 1),
                kind == Kind.SKILL && paths.size() > 1
                        ? List.of(paths.size() + " arquivos")
                        : List.of(),
                List.copyOf(paths));
    }

    static Contents contents(
            Function<ChangedFile, byte[]> before, Function<ChangedFile, byte[]> after) {
        return new Contents() {
            @Override
            public byte[] before(ChangedFile file) {
                return file.change() == Change.ADDED ? null : before.apply(file);
            }

            @Override
            public byte[] after(ChangedFile file) {
                return file.change() == Change.DELETED ? null : after.apply(file);
            }
        };
    }

    /** Nomes {@code versão:caminho} necessários para descrever estes arquivos. */
    static List<String> names(List<ChangedFile> files, String prefix, String before, String after) {
        var names = new ArrayList<String>();
        for (var original : files) {
            for (var file : split(original)) {
                var path =
                        file.path().startsWith(prefix)
                                ? file.path().substring(prefix.length())
                                : "";
                if (isConfiguration(path)) {
                    names.add(before + ":" + file.path());
                    names.add(after + ":" + file.path());
                }
            }
        }
        return names;
    }

    static Contents fromBlobs(Map<String, byte[]> blobs, String before, String after) {
        return contents(
                file -> blobs.get(before + ":" + file.path()),
                file -> blobs.get(after + ":" + file.path()));
    }
}
