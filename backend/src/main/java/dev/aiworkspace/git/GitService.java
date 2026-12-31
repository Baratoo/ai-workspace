package dev.aiworkspace.git;

import dev.aiworkspace.git.GitRepositoryInspector.Refused;
import dev.aiworkspace.git.GitRunner.GitFailure;
import dev.aiworkspace.git.GitStatus.State;
import dev.aiworkspace.project.ProjectService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Branch e quantidade de alterações pendentes. Nunca grava no repositório. */
@Service
class GitService {

    private static final List<String> STATUS =
            List.of(
                    "status",
                    "--porcelain=v2",
                    "--branch",
                    "--untracked-files=normal",
                    "--ignore-submodules=all",
                    "--no-renames",
                    "-z",
                    "--",
                    ".");

    private final ProjectService projects;
    private final GitRunner git;
    private final GitRepositoryInspector inspector;

    GitService(ProjectService projects, GitRunner git, GitRepositoryInspector inspector) {
        this.projects = projects;
        this.git = git;
        this.inspector = inspector;
    }

    GitStatus status(String projectId) {
        var project = projects.root(projectId);
        if (!git.available()) {
            return GitStatus.without(
                    State.UNAVAILABLE, "O Git não foi encontrado neste computador.");
        }
        try {
            var repository = inspector.inspect(project, projects.authorizedRoot(projectId));
            if (repository == null) {
                return GitStatus.without(State.NOT_REPOSITORY, null);
            }
            var output =
                    git.runIn(
                            project,
                            repository.gitDirectory(),
                            repository.workTree(),
                            STATUS,
                            repository.overrides());
            return parse(new String(output.readAllBytes(), StandardCharsets.UTF_8));
        } catch (Refused e) {
            return GitStatus.without(State.REFUSED, e.getMessage());
        } catch (GitFailure | IOException e) {
            LoggerFactory.getLogger(GitService.class)
                    .warn("Consulta ao Git falhou: {}", e.getMessage());
            return GitStatus.without(State.FAILED, "O Git não respondeu para este repositório.");
        }
    }

    private static GitStatus parse(String output) {
        String branch = null;
        String commit = null;
        var changes = 0;
        for (var line : output.split("\0")) {
            if (line.startsWith("# branch.oid ")) {
                var oid = line.substring(13);
                commit = oid.equals("(initial)") ? null : oid;
            } else if (line.startsWith("# branch.head ")) {
                var head = line.substring(14);
                branch = head.equals("(detached)") ? null : head;
            } else if (!line.isEmpty() && "1u?".indexOf(line.charAt(0)) >= 0) {
                changes++;
            }
        }
        return new GitStatus(State.OK, branch, commit, changes, null);
    }
}
