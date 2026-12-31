package dev.aiworkspace.resource;

import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.resource.GitHubClient.TreeEntry;
import dev.aiworkspace.resource.ImportedSkillRepository.ImportedSkill;
import dev.aiworkspace.shared.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Compara uma Skill importada com a origem e prepara a atualização. */
@Service
class SkillUpdateService {

    enum State {
        UP_TO_DATE,
        AVAILABLE,
        /** A pasta não existe mais na origem. */
        REMOVED_UPSTREAM
    }

    /**
     * @param remoteChanges arquivos que mudaram na origem desde o commit instalado
     * @param localChanges arquivos que você mudou, criou ou apagou desde a instalação
     */
    record Update(
            State state,
            String installedCommit,
            String remoteCommit,
            List<String> remoteChanges,
            List<String> localChanges) {}

    private final GitHubClient github;
    private final ImportService imports;
    private final ResourceReader reader;
    private final ResourceService resources;

    SkillUpdateService(
            GitHubClient github,
            ImportService imports,
            ResourceReader reader,
            ResourceService resources) {
        this.github = github;
        this.imports = imports;
        this.reader = reader;
        this.resources = resources;
    }

    private record Comparison(ImportSource.GitHub remote, String path, Update update) {}

    Update check(ResourceRef ref) {
        return compare(ref).update();
    }

    /**
     * Arquivos que só existem aqui são mantidos. Os que você alterou e a origem também tem são
     * substituídos, e a prévia avisa quais.
     */
    Preview planUpdate(ResourceRef ref) {
        var comparison = compare(ref);
        if (comparison.update().state() != State.AVAILABLE) {
            throw ApiException.rejected("NO_CHANGES", "A Skill já está na versão mais recente.");
        }
        var files = comparison.remote().files(comparison.path());
        if (ResourceInspector.inspect(files, "SKILL.md").stream()
                .anyMatch(finding -> finding.level() == ResourceInspector.Level.BLOCKING)) {
            throw ApiException.rejected(
                    "BLOCKED", "A versão nova virou também um plugin e não pode ser instalada.");
        }
        var origin = resources.origin(ref);
        var original = originalFiles(origin);
        var result = new ArrayList<>(files);
        var remoteNames = files.stream().map(ResourceFile::path).collect(Collectors.toSet());
        for (var local : reader.read(ref).files()) {
            if (!original.containsKey(local.path()) && !remoteNames.contains(local.path())) {
                result.add(local);
            }
        }
        var overwritten =
                comparison.update().localChanges().stream()
                        .filter(path -> remoteNames.contains(path) || original.containsKey(path))
                        .toList();
        var preview =
                resources.planFiles(
                        ref,
                        result,
                        true,
                        "skill.update",
                        "Atualizar Skill " + ref.path(),
                        resources.originMeta(
                                ref,
                                ImportService.origin(
                                        comparison.remote(), comparison.path(), files)));
        if (overwritten.isEmpty()) {
            return preview;
        }
        var warnings = new ArrayList<String>();
        warnings.add(
                "Você alterou estes arquivos, e a versão da origem vai substituí-los: "
                        + String.join(", ", overwritten)
                        + ".");
        warnings.addAll(preview.warnings());
        return new Preview(
                preview.id(),
                preview.title(),
                warnings,
                preview.widens(),
                preview.fingerprint(),
                preview.files());
    }

    private Comparison compare(ResourceRef ref) {
        var origin = resources.origin(ref);
        if (origin == null) {
            throw ApiException.notFound("Esta Skill não foi importada do GitHub pelo aplicativo.");
        }
        var installed = GitHubUrl.parse(origin.sourceUrl());
        var rest = installed.rest();
        var path = String.join("/", rest.subList(1, rest.size()));
        var remote =
                imports.open(
                        ResourceKind.SKILL,
                        new GitHubUrl(
                                installed.owner(),
                                installed.repository(),
                                origin.ref() == null
                                        ? List.of()
                                        : List.of(origin.ref().split("/"))));
        var original = originalFiles(origin);
        var localChanges = localChanges(ref, original);
        var present =
                remote.tree().stream()
                        .anyMatch(entry ->
                                entry.path()
                                        .equals(path.isEmpty() ? "SKILL.md" : path + "/SKILL.md"));
        var remoteChanges =
                present
                        ? differences(original, byName(remote.entriesOf(path), path))
                        : List.<String>of();
        var state =
                !present
                        ? State.REMOVED_UPSTREAM
                        : remoteChanges.isEmpty() ? State.UP_TO_DATE : State.AVAILABLE;
        return new Comparison(
                remote,
                path,
                new Update(state, origin.commit(), remote.commit(), remoteChanges, localChanges));
    }

    /** Nome e hash de cada arquivo no commit instalado. */
    private Map<String, String> originalFiles(ImportedSkill origin) {
        var url = GitHubUrl.parse(origin.sourceUrl());
        var path = String.join("/", url.rest().subList(1, url.rest().size()));
        var tree =
                new ImportSource.GitHub(
                        github,
                        url,
                        origin.commit(),
                        null,
                        path,
                        ResourceKind.SKILL,
                        github.tree(url.owner(), url.repository(), origin.commit()));
        return byName(tree.entriesOf(path), path);
    }

    private static Map<String, String> byName(List<TreeEntry> entries, String folder) {
        return entries.stream()
                .collect(
                        Collectors.toMap(
                                entry ->
                                        folder.isEmpty()
                                                ? entry.path()
                                                : entry.path().substring(folder.length() + 1),
                                TreeEntry::sha));
    }

    private List<String> localChanges(ResourceRef ref, Map<String, String> original) {
        var local =
                reader.read(ref).files().stream()
                        .collect(
                                Collectors.toMap(
                                        ResourceFile::path,
                                        file -> GitHubClient.blobSha(file.content())));
        return differences(original, local);
    }

    private static List<String> differences(Map<String, String> before, Map<String, String> after) {
        var names = new TreeSet<>(before.keySet());
        names.addAll(after.keySet());
        return names.stream()
                .filter(name -> !java.util.Objects.equals(before.get(name), after.get(name)))
                .toList();
    }
}
