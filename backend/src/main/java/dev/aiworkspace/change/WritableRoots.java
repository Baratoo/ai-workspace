package dev.aiworkspace.change;

import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import java.nio.file.Path;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Onde o aplicativo pode gravar agora: projetos cadastrados e, com permissão própria, ~/.claude.
 */
@Component
public class WritableRoots {

    private final ProjectService projects;
    private final ClaudeLocations locations;

    WritableRoots(ProjectService projects, ClaudeLocations locations) {
        this.projects = projects;
        this.locations = locations;
    }

    /** {@code projectId} é ignorado no escopo pessoal. */
    public Path of(Scope scope, String projectId) {
        return switch (scope) {
            case PROJECT, LOCAL -> projects.root(projectId);
            case USER ->
                    locations
                            .personalWritable()
                            .orElseThrow(() ->
                                    new ApiException(
                                            HttpStatus.FORBIDDEN,
                                            "PERSONAL_READ_ONLY",
                                            "Falta sua permissão para alterar a"
                                                    + " configuração pessoal."));
            case MANAGED ->
                    throw new ApiException(
                            HttpStatus.FORBIDDEN,
                            "MANAGED",
                            "Esta configuração é definida pela organização.");
        };
    }

    /** Confere de novo na hora de gravar: a permissão pode ter sido retirada depois da prévia. */
    void requireWritable(Path root) {
        var allowed =
                locations.personalWritable().filter(root::equals).isPresent()
                        || projects.roots().contains(root);
        if (!allowed) {
            throw ApiException.accessDenied();
        }
    }
}
