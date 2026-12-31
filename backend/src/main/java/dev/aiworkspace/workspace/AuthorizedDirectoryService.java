package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.workspace.AuthorizedDirectory.Kind;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuthorizedDirectoryService {

    private final AuthorizedDirectoryRepository repository;
    private final AuthorizedPathResolver resolver;

    AuthorizedDirectoryService(
            AuthorizedDirectoryRepository repository, AuthorizedPathResolver resolver) {
        this.repository = repository;
        this.resolver = resolver;
    }

    public List<AuthorizedDirectory> findAll() {
        return repository.findAll();
    }

    public AuthorizedDirectory get(String id) {
        return repository.findById(id).orElseThrow(ApiException::notFound);
    }

    public AuthorizedDirectory authorizeCollection(String rawPath) {
        return save(resolver.resolveRoot(rawPath), Kind.COLLECTION);
    }

    /** Usa a autorização mais próxima que já cobre a pasta; só cria outra se não houver. */
    public AuthorizedDirectory authorizeProject(Path realPath) {
        return repository.findAll().stream()
                .filter(directory -> realPath.startsWith(directory.root()))
                .max(Comparator.comparingInt(directory -> directory.root().getNameCount()))
                .orElseGet(() -> save(realPath, Kind.PROJECT));
    }

    /** Remove a autorização e os projetos que dependem dela; nada é apagado do disco. */
    public void revoke(String id) {
        if (!repository.deleteById(id)) {
            throw ApiException.notFound();
        }
    }

    private AuthorizedDirectory save(Path root, Kind kind) {
        return repository.save(
                new AuthorizedDirectory(
                        UUID.randomUUID().toString(), root.toString(), kind, Instant.now()));
    }
}
