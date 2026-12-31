package dev.aiworkspace.workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class AuthorizedDirectoryService {

    static final int MAX_ENTRIES = 1_000;

    private static final Comparator<DirectoryEntry> FOLDERS_FIRST =
            Comparator.comparing(
                            (DirectoryEntry entry) -> entry.type() != DirectoryEntry.Type.DIRECTORY)
                    .thenComparing(DirectoryEntry::name, String.CASE_INSENSITIVE_ORDER);

    private final AuthorizedDirectoryRepository repository;
    private final AuthorizedPathResolver resolver;

    AuthorizedDirectoryService(
            AuthorizedDirectoryRepository repository, AuthorizedPathResolver resolver) {
        this.repository = repository;
        this.resolver = resolver;
    }

    List<AuthorizedDirectory> findAll() {
        return repository.findAll();
    }

    AuthorizedDirectory authorize(String rawPath) {
        var root = resolver.resolveRoot(rawPath);
        return repository.save(
                new AuthorizedDirectory(
                        UUID.randomUUID().toString(), root.toString(), Instant.now()));
    }

    /** Remove apenas a autorização; nada é apagado do disco. */
    void revoke(String id) {
        if (!repository.deleteById(id)) {
            throw WorkspaceException.notFound();
        }
    }

    Listing list(String id, String relativePath) {
        var root = repository.findById(id).orElseThrow(WorkspaceException::notFound);
        var folder = resolver.resolveInside(Path.of(root.path()), relativePath);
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
            throw WorkspaceException.accessDenied();
        }
        entries.sort(FOLDERS_FIRST);
        return new Listing(entries, truncated);
    }

    private static DirectoryEntry describe(Path path) throws IOException {
        var attributes =
                Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        var name = path.getFileName().toString();
        if (attributes.isSymbolicLink() || attributes.isOther()) { // junction = isOther
            return new DirectoryEntry(name, DirectoryEntry.Type.LINK, null);
        }
        return attributes.isDirectory()
                ? new DirectoryEntry(name, DirectoryEntry.Type.DIRECTORY, null)
                : new DirectoryEntry(name, DirectoryEntry.Type.FILE, attributes.size());
    }

    record Listing(List<DirectoryEntry> entries, boolean truncated) {}
}
