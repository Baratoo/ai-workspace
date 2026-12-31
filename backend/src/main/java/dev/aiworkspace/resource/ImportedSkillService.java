package dev.aiworkspace.resource;

import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.workspace.FolderInstaller;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Skills que a versão 0.1 removeu e guardou à parte. As remoções novas são desfeitas pela operação.
 */
@Service
class ImportedSkillService {

    private static final String SKILLS_FOLDER = ".claude/skills/";

    private final ProjectService projects;
    private final ImportedSkillRepository repository;
    private final FolderInstaller installer;
    private final Path removedFolder;

    ImportedSkillService(
            ProjectService projects,
            ImportedSkillRepository repository,
            FolderInstaller installer,
            @Value("${app.data-dir}") Path dataDirectory) {
        this.projects = projects;
        this.repository = repository;
        this.installer = installer;
        this.removedFolder = dataDirectory.resolve("removed-skills");
    }

    record Removed(String id, String name, Instant removedAt) {}

    List<Removed> removed(String projectId) {
        return repository.findRemoved(projects.root(projectId).toString()).stream()
                .map(skill -> new Removed(skill.id(), skill.name(), skill.removedAt()))
                .toList();
    }

    @Transactional
    void restore(String projectId, String id) {
        var root = projects.root(projectId);
        var skill =
                repository.findRemoved(root.toString()).stream()
                        .filter(candidate -> candidate.id().equals(id))
                        .findFirst()
                        .orElseThrow(
                                () -> ApiException.notFound("Esta Skill não está mais guardada."));
        var folder = SKILLS_FOLDER + skill.name();
        if (!installer.exists(root, folder)) {
            repository
                    .findInstalled(root.toString(), skill.name())
                    .ifPresent(old -> repository.delete(old.id()));
            repository.markInstalled(id);
        }
        installer.create(root, folder, installer.read(realRemovedFolder(), id));
        FolderInstaller.deleteQuietly(removedFolder.resolve(id));
    }

    private Path realRemovedFolder() {
        try {
            return removedFolder.toRealPath();
        } catch (IOException e) {
            throw ApiException.notFound("Esta Skill não está mais guardada.");
        }
    }
}
