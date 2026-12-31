package dev.aiworkspace.skill;

import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.skill.ImportedSkillRepository.ImportedSkill;
import dev.aiworkspace.workspace.FolderInstaller;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Origem, remoção e restauração das Skills que o aplicativo instalou. As outras não são tocadas.
 */
@Service
class ImportedSkillService {

    private static final int KEEP_REMOVED = 20;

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

    /**
     * @param modified os arquivos não são mais os que vieram do GitHub
     */
    record Origin(String url, String commit, Instant installedAt, boolean modified) {}

    record Removed(String id, String name, Instant removedAt) {}

    /** Nulo se a Skill não foi instalada pelo aplicativo. */
    Origin origin(String projectId, String name) {
        var root = projects.root(projectId);
        return repository
                .findInstalled(root.toString(), name)
                .map(skill ->
                        new Origin(
                                skill.sourceUrl(),
                                skill.commit(),
                                skill.installedAt(),
                                isModified(root, skill)))
                .orElse(null);
    }

    @Transactional
    void remove(String projectId, String name) {
        var root = projects.root(projectId);
        var skill =
                repository
                        .findInstalled(root.toString(), name)
                        .orElseThrow(() ->
                                ApiException.notFound(
                                        "O aplicativo só remove Skills que ele instalou."));
        var folder = SkillImportService.SKILLS_FOLDER + skill.name();
        if (!installer.exists(root, folder)) {
            repository.delete(skill.id());
            return;
        }
        keep(skill.id(), installer.read(root, folder));
        repository.markRemoved(skill.id(), Instant.now());
        installer.remove(root, folder);
        expire(root);
    }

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
        var folder = SkillImportService.SKILLS_FOLDER + skill.name();
        if (!installer.exists(root, folder)) {
            repository
                    .findInstalled(root.toString(), skill.name())
                    .ifPresent(old -> repository.delete(old.id()));
            repository.markInstalled(id);
        }
        installer.create(root, folder, installer.read(realRemovedFolder(), id));
        FolderInstaller.deleteQuietly(removedFolder.resolve(id));
    }

    private boolean isModified(Path root, ImportedSkill skill) {
        try {
            var files =
                    installer
                            .read(root, SkillImportService.SKILLS_FOLDER + skill.name())
                            .entrySet()
                            .stream()
                            .map(file -> new SkillFile(file.getKey(), file.getValue()))
                            .toList();
            return !SkillFile.fingerprint(files).equals(skill.fingerprint());
        } catch (ApiException e) {
            return true;
        }
    }

    /** Cópia completa antes de remover; se falhar, nada é removido. */
    private void keep(String id, Map<String, byte[]> files) {
        var folder = removedFolder.resolve(id);
        try {
            FolderInstaller.deleteQuietly(folder);
            Files.createDirectories(folder);
            for (var file : files.entrySet()) {
                var path = folder.resolve(file.getKey());
                Files.createDirectories(path.getParent());
                Files.write(path, file.getValue());
            }
        } catch (IOException e) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "BACKUP_FAILED",
                    "Não foi possível guardar uma cópia. A Skill não foi removida.");
        }
    }

    private Path realRemovedFolder() {
        try {
            return removedFolder.toRealPath();
        } catch (IOException e) {
            throw ApiException.notFound("Esta Skill não está mais guardada.");
        }
    }

    private void expire(Path root) {
        repository.findRemoved(root.toString()).stream()
                .skip(KEEP_REMOVED)
                .forEach(old -> {
                    repository.delete(old.id());
                    FolderInstaller.deleteQuietly(removedFolder.resolve(old.id()));
                });
    }
}
