package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** Lista uma pasta dentro de uma raiz autorizada, sem seguir links. */
@Component
public class DirectoryLister {

    static final int MAX_ENTRIES = 1_000;

    private static final Comparator<DirectoryEntry> FOLDERS_FIRST =
            Comparator.comparing(
                            (DirectoryEntry entry) -> entry.type() != DirectoryEntry.Type.DIRECTORY)
                    .thenComparing(DirectoryEntry::name, String.CASE_INSENSITIVE_ORDER);

    private final AuthorizedPathResolver resolver;

    DirectoryLister(AuthorizedPathResolver resolver) {
        this.resolver = resolver;
    }

    public Listing list(Path root, String relativePath) {
        var folder = resolver.resolveInside(root, relativePath);
        var entries = new ArrayList<DirectoryEntry>();
        var truncated = false;
        try (var stream = Files.newDirectoryStream(folder)) {
            for (var path : stream) {
                if (entries.size() == MAX_ENTRIES) {
                    truncated = true;
                    break;
                }
                entries.add(describe(path));
            }
        } catch (IOException e) {
            throw ApiException.accessDenied();
        }
        entries.sort(FOLDERS_FIRST);
        return new Listing(entries, truncated);
    }

    private static DirectoryEntry describe(Path path) throws IOException {
        var attributes =
                Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        var name = path.getFileName().toString();
        if (isLink(attributes)) {
            return new DirectoryEntry(name, DirectoryEntry.Type.LINK, null);
        }
        return attributes.isDirectory()
                ? new DirectoryEntry(name, DirectoryEntry.Type.DIRECTORY, null)
                : new DirectoryEntry(name, DirectoryEntry.Type.FILE, attributes.size());
    }

    /** No Windows, junctions aparecem como {@code isOther}. */
    public static boolean isLink(BasicFileAttributes attributes) {
        return attributes.isSymbolicLink() || attributes.isOther();
    }

    public record Listing(List<DirectoryEntry> entries, boolean truncated) {}
}
