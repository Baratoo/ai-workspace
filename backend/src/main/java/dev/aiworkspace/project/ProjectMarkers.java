package dev.aiworkspace.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** O que os nomes de arquivos no topo de uma pasta revelam sobre ela. Nada é lido por dentro. */
record ProjectMarkers(boolean claude, boolean git, List<String> technologies) {

    static final ProjectMarkers NONE = new ProjectMarkers(false, false, List.of());

    private static final Set<String> CLAUDE =
            Set.of(".claude", "claude.md", "claude.local.md", "agents.md", ".mcp.json");

    private static final Map<String, String> BY_NAME =
            Map.of(
                    "pom.xml", "Java (Maven)",
                    "build.gradle", "Java (Gradle)",
                    "build.gradle.kts", "Java (Gradle)",
                    "package.json", "Node.js",
                    "pyproject.toml", "Python",
                    "go.mod", "Go",
                    "cargo.toml", "Rust",
                    "composer.json", "PHP");

    private static final Map<String, String> BY_EXTENSION =
            Map.of(
                    "dproj", "Delphi",
                    "groupproj", "Delphi",
                    "sln", ".NET",
                    "csproj", ".NET");

    static ProjectMarkers of(Iterable<Path> children) {
        var claude = false;
        var git = false;
        var technologies = new TreeSet<String>();
        for (var child : children) {
            var name = child.getFileName().toString().toLowerCase(Locale.ROOT);
            claude |= CLAUDE.contains(name);
            git |= name.equals(".git");
            var technology =
                    BY_NAME.getOrDefault(
                            name, BY_EXTENSION.get(name.substring(name.lastIndexOf('.') + 1)));
            if (technology != null) {
                technologies.add(technology);
            }
        }
        return new ProjectMarkers(claude, git, List.copyOf(technologies));
    }

    static ProjectMarkers read(Path folder) {
        try (var children = Files.newDirectoryStream(folder)) {
            return of(children);
        } catch (IOException e) {
            return NONE;
        }
    }

    boolean any() {
        return claude || git || !technologies.isEmpty();
    }
}
