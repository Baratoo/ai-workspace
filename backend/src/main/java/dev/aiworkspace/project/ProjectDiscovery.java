package dev.aiworkspace.project;

import dev.aiworkspace.workspace.DirectoryLister;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Procura projetos dentro de um diretório.
 *
 * <p>Busca em largura: ao encontrar um projeto, não entra nele, para que um monorepo conte uma vez.
 * A raiz é exceção, porque o usuário disse que ela contém vários.
 */
@Component
class ProjectDiscovery {

    static final int MAX_DEPTH = 3;

    private static final Set<String> IGNORED =
            Set.of(
                    "node_modules",
                    "target",
                    "build",
                    "dist",
                    "out",
                    "bin",
                    "obj",
                    "vendor",
                    "venv",
                    "__history",
                    "__recovery");

    private final int maxFolders;
    private final Duration timeLimit;

    ProjectDiscovery() {
        this(20_000, Duration.ofSeconds(10));
    }

    ProjectDiscovery(int maxFolders, Duration timeLimit) {
        this.maxFolders = maxFolders;
        this.timeLimit = timeLimit;
    }

    Result find(Path root) {
        var deadline = System.nanoTime() + timeLimit.toNanos();
        var found = new ArrayList<Found>();
        var pending = new ArrayDeque<Folder>();
        pending.add(new Folder(root, 0));
        var visited = 0;
        while (!pending.isEmpty()) {
            if (visited++ == maxFolders || System.nanoTime() > deadline) {
                return new Result(sorted(found), true);
            }
            var folder = pending.remove();
            var children = children(folder.path());
            var markers = ProjectMarkers.of(children);
            if (markers.any()) {
                found.add(new Found(folder.path(), markers));
            }
            if (folder.depth() == MAX_DEPTH || (markers.any() && folder.depth() > 0)) {
                continue;
            }
            for (var child : children) {
                if (isSearchable(child)) {
                    pending.add(new Folder(child, folder.depth() + 1));
                }
            }
        }
        return new Result(sorted(found), false);
    }

    private static List<Path> children(Path folder) {
        var children = new ArrayList<Path>();
        try (var stream = Files.newDirectoryStream(folder)) {
            stream.forEach(children::add);
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            return List.of(); // sem permissão ou removida durante a busca
        }
        return children;
    }

    private static boolean isSearchable(Path path) {
        var name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.startsWith(".") || name.startsWith("$") || IGNORED.contains(name)) {
            return false;
        }
        try {
            var attributes =
                    Files.readAttributes(
                            path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return attributes.isDirectory() && !DirectoryLister.isLink(attributes);
        } catch (IOException e) {
            return false;
        }
    }

    private static List<Found> sorted(List<Found> found) {
        found.sort(
                Comparator.comparing(
                        item -> item.path().toString(), String.CASE_INSENSITIVE_ORDER));
        return found;
    }

    private record Folder(Path path, int depth) {}

    record Found(Path path, ProjectMarkers markers) {}

    record Result(List<Found> found, boolean partial) {}
}
