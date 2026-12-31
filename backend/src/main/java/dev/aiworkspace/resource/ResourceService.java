package dev.aiworkspace.resource;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.Draft;
import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.change.OperationHistory;
import dev.aiworkspace.change.OperationHistory.Version;
import dev.aiworkspace.change.WritableRoots;
import dev.aiworkspace.claude.ClaudeLocations;
import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.config.SettingsService;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.SafeWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Prepara mudanças em Skills, subagents e rules. Nada é gravado aqui: tudo vira uma prévia. */
@Service
public class ResourceService {

    private final ResourceReader reader;
    private final ChangeService changes;
    private final WritableRoots roots;
    private final ImportedSkillRepository imported;
    private final ProjectService projects;
    private final ClaudeLocations locations;
    private final OperationHistory history;

    ResourceService(
            ResourceReader reader,
            ChangeService changes,
            WritableRoots roots,
            ImportedSkillRepository imported,
            ProjectService projects,
            ClaudeLocations locations,
            OperationHistory history) {
        this.reader = reader;
        this.changes = changes;
        this.roots = roots;
        this.imported = imported;
        this.projects = projects;
        this.locations = locations;
        this.history = history;
    }

    public Preview planCreate(ResourceRef ref, String text) {
        requireNew(ref);
        var file = new ResourceFile(ref.entry(), TextDocument.empty().encode(text));
        requireHeader(ref, text);
        return changes.plan(
                Draft.of(
                                ref.kind().type("create"),
                                ref.projectId(),
                                "Criar " + ref.kind().label() + " " + ref.displayName(),
                                List.of(change(ref, file.path(), null, file.content())))
                        .warn(warnings(ref))
                        .widening(widens(ref, file.path(), "", text)));
    }

    /** Altera ou cria um arquivo do recurso. {@code baseHash} é a versão que o usuário abriu. */
    public Preview planSave(ResourceRef ref, String path, String text, String baseHash) {
        requireEditable(ref);
        SafePaths.requireSafe(List.of(path));
        var current = current(ref, path, baseHash);
        var format = current == null ? TextDocument.empty() : TextDocument.decode(current);
        if (format.problem() != null) {
            throw ApiException.rejected("READ_ONLY", format.problem());
        }
        if (path.equals(ref.entry())) {
            requireHeader(ref, text);
        }
        return changes.plan(
                Draft.of(
                                ref.kind().type("update"),
                                ref.projectId(),
                                "Alterar " + ref.kind().label() + " " + ref.displayName(),
                                List.of(change(ref, path, current, format.encode(text))))
                        .widening(widens(ref, path, format.text(), text)));
    }

    /** Apaga um arquivo auxiliar de uma Skill. */
    Preview planDeleteFile(ResourceRef ref, String path, String baseHash) {
        requireEditable(ref);
        SafePaths.requireSafe(List.of(path));
        if (path.equals(ref.entry())) {
            throw ApiException.rejected("READ_ONLY", "SKILL.md não pode ser apagado sozinho.");
        }
        return changes.plan(
                Draft.of(
                        ref.kind().type("update"),
                        ref.projectId(),
                        "Apagar " + path + " da Skill " + ref.displayName(),
                        List.of(change(ref, path, current(ref, path, baseHash), null))));
    }

    /** Copia para outro projeto ou escopo. Com {@code replace}, o destino fica igual à origem. */
    public Preview planCopy(ResourceRef source, Scope scope, String projectId, boolean replace) {
        var contents = reader.read(source);
        requireComplete(contents);
        var target = source.at(scope, projectId);
        requireEditable(target);
        var meta = originMeta(target, origin(source));
        return planFiles(
                target,
                contents.files(),
                replace,
                source.kind().type("copy"),
                "Copiar " + source.kind().label() + " " + source.displayName(),
                meta);
    }

    /** Deixa o destino com exatamente estes arquivos. */
    Preview planFiles(
            ResourceRef target,
            List<ResourceFile> files,
            boolean replace,
            String type,
            String title,
            Map<String, String> meta) {
        var warnings = new ArrayList<>(warnings(target));
        var before = new HashMap<String, byte[]>();
        if (reader.exists(target)) {
            if (!replace) {
                throw ApiException.conflict(
                        "RESOURCE_EXISTS",
                        "O destino já tem este " + target.kind().label() + ". Nada foi alterado.");
            }
            var existing = reader.read(target);
            requireComplete(existing);
            existing.files().forEach(file -> before.put(file.path(), file.content()));
            warnings.add("O destino já tem uma versão, que será substituída.");
        }
        var result = new ArrayList<FileChange>();
        for (var file : files) {
            result.add(change(target, file.path(), before.remove(file.path()), file.content()));
        }
        before.forEach((path, content) -> result.add(change(target, path, content, null)));
        return changes.plan(
                Draft.of(type, target.projectId(), title, result).warn(warnings).with(meta));
    }

    /**
     * Mudanças para o recurso ficar com estes arquivos, sem planejar: quem leva vários de uma vez
     * junta tudo em uma operação.
     */
    public List<FileChange> changesTo(ResourceRef target, List<ResourceFile> files) {
        requireInstallable(target, files);
        requireEditable(target);
        var before = new HashMap<String, byte[]>();
        if (reader.exists(target)) {
            var existing = reader.read(target);
            requireComplete(existing);
            existing.files().forEach(file -> before.put(file.path(), file.content()));
        }
        var result = new ArrayList<FileChange>();
        for (var file : files) {
            result.add(change(target, file.path(), before.remove(file.path()), file.content()));
        }
        before.forEach((path, content) -> result.add(change(target, path, content, null)));
        return result;
    }

    /** Só confere os arquivos; serve também ao que ainda não tem destino. */
    public static void requireInstallable(ResourceRef target, List<ResourceFile> files) {
        SafePaths.requireSafe(files.stream().map(ResourceFile::path).toList());
        SafePaths.requireSafe(List.of(target.path()));
        if (target.kind() == ResourceKind.SKILL) {
            SafePaths.requireValidName(target.path());
        } else if (files.size() != 1 || !target.path().endsWith(".md")) {
            throw ApiException.rejected("INVALID_ITEM", "O recurso precisa ser um arquivo .md.");
        }
        requireHeader(
                target,
                files.stream()
                        .filter(file -> file.path().equals(target.entry()))
                        .findFirst()
                        .orElseThrow(() ->
                                ApiException.rejected(
                                        "INVALID_ITEM", "Falta o arquivo " + target.entry() + "."))
                        .text());
        ResourceInspector.inspect(files, target.entry()).stream()
                .filter(finding -> finding.level() == ResourceInspector.Level.BLOCKING)
                .findFirst()
                .ifPresent(finding -> {
                    throw ApiException.rejected("BLOCKED", finding.title() + ".");
                });
    }

    /** Pontos de atenção do recurso, em uma linha cada. */
    public static List<String> attention(ResourceRef ref, List<ResourceFile> files) {
        return ResourceInspector.inspect(files, ref.entry()).stream()
                .filter(finding -> finding.level() == ResourceInspector.Level.ATTENTION)
                .map(finding ->
                        ref.displayName()
                                + ": "
                                + finding.title()
                                + (finding.items().isEmpty()
                                        ? ""
                                        : " (" + String.join(", ", finding.items()) + ")"))
                .toList();
    }

    public boolean widens(ResourceRef target, List<ResourceFile> files) {
        var before = reader.exists(target) ? text(target, reader.read(target).files()) : "";
        return widens(target, target.entry(), before, text(target, files));
    }

    private static String text(ResourceRef ref, List<ResourceFile> files) {
        return files.stream()
                .filter(file -> file.path().equals(ref.entry()))
                .map(ResourceFile::text)
                .findFirst()
                .orElse("");
    }

    public Preview planRemove(ResourceRef ref) {
        requireWritable(ref);
        var contents = reader.read(ref);
        requireComplete(contents);
        return changes.plan(
                Draft.of(
                                ref.kind().type("remove"),
                                ref.projectId(),
                                "Remover " + ref.kind().label() + " " + ref.displayName(),
                                contents.files().stream()
                                        .map(file -> change(ref, file.path(), file.content(), null))
                                        .toList())
                        .with(originMeta(ref, null)));
    }

    /** Versões guardadas pelo aplicativo, da mais nova para a mais antiga. */
    List<Version> versions(ResourceRef ref) {
        return history.versions(reader.root(ref.scope(), ref.projectId()), ref.location());
    }

    /** Volta o recurso inteiro ao que era antes da operação. */
    Preview planRestore(ResourceRef ref, String operationId) {
        requireWritable(ref);
        var root = reader.root(ref.scope(), ref.projectId());
        var now = new LinkedHashMap<String, byte[]>();
        if (reader.exists(ref)) {
            var contents = reader.read(ref);
            requireComplete(contents);
            contents.files().forEach(file -> now.put(ref.locationOf(file.path()), file.content()));
        }
        var then = history.before(root, ref.location(), operationId, now);
        var files = new ArrayList<FileChange>();
        then.forEach(
                (path, content) -> files.add(new FileChange(root, path, now.get(path), content)));
        now.forEach((path, content) -> {
            if (!then.containsKey(path)) {
                files.add(new FileChange(root, path, content, null));
            }
        });
        return changes.plan(
                Draft.of(
                        ref.kind().type("restore"),
                        ref.projectId(),
                        "Restaurar " + ref.kind().label() + " " + ref.displayName(),
                        files));
    }

    // Origem
    // ---------------------------------------------------------------------------------------

    /** Origem de uma Skill importada, ou nulo. */
    ImportedSkillRepository.ImportedSkill origin(ResourceRef ref) {
        return ref.kind() == ResourceKind.SKILL
                ? imported.findInstalled(
                                reader.root(ref.scope(), ref.projectId()).toString(), ref.path())
                        .orElse(null)
                : null;
    }

    /** Dados para que a origem acompanhe a operação e o desfazer. */
    Map<String, String> originMeta(
            ResourceRef target, ImportedSkillRepository.ImportedSkill newOrigin) {
        return target.kind() == ResourceKind.SKILL
                ? OriginTracker.meta(
                        reader.root(target.scope(), target.projectId()),
                        target.path(),
                        newOrigin,
                        origin(target))
                : Map.of();
    }

    // Conferências
    // ---------------------------------------------------------------------------------

    private FileChange change(ResourceRef ref, String path, byte[] before, byte[] after) {
        return new FileChange(writableRoot(ref), ref.locationOf(path), before, after);
    }

    private Path writableRoot(ResourceRef ref) {
        return roots.of(ref.scope(), ref.projectId());
    }

    private void requireWritable(ResourceRef ref) {
        writableRoot(ref);
        SafePaths.requireSafe(List.of(ref.path()));
    }

    private void requireEditable(ResourceRef ref) {
        requireWritable(ref);
        switch (ref.kind()) {
            case SKILL -> SafePaths.requireValidName(ref.path());
            case AGENT, RULE -> {
                if (!ref.path().endsWith(".md") || ref.path().length() < 4) {
                    throw ApiException.rejected(
                            "INVALID_NAME", "O arquivo precisa terminar em .md.");
                }
            }
            case COMMAND ->
                    throw ApiException.rejected(
                            "READ_ONLY", "Comandos são o formato antigo. Crie uma Skill.");
        }
    }

    private void requireNew(ResourceRef ref) {
        requireEditable(ref);
        if (reader.exists(ref)) {
            throw ApiException.conflict(
                    "RESOURCE_EXISTS", "Já existe um " + ref.kind().label() + " com este nome.");
        }
    }

    /** Impede gravar um cabeçalho que o Claude Code não conseguiria ler. */
    private static void requireHeader(ResourceRef ref, String text) {
        var header = FrontMatter.parse(text);
        if (!header.valid()) {
            throw ApiException.rejected("INVALID_HEADER", "O cabeçalho YAML é inválido.");
        }
        if (ref.kind() == ResourceKind.AGENT
                && (blank(header.text("name")) || blank(header.text("description")))) {
            throw ApiException.rejected(
                    "INVALID_HEADER", "Um subagent precisa de nome e descrição.");
        }
        if (ref.kind() == ResourceKind.AGENT && header.text("name").contains(":")) {
            throw ApiException.rejected(
                    "INVALID_HEADER", "O nome do subagent não pode ter dois-pontos.");
        }
    }

    /** Skill e comando que aprovam mais ferramentas, ou subagent com modo mais permissivo. */
    private static boolean widens(ResourceRef ref, String path, String before, String after) {
        if (!path.equals(ref.entry()) || ref.kind() == ResourceKind.RULE) {
            return false;
        }
        var old = FrontMatter.parse(before);
        var now = FrontMatter.parse(after);
        if (ref.kind() == ResourceKind.AGENT) {
            return SettingsService.modeLevel(now.text("permissionMode"))
                    > SettingsService.modeLevel(old.text("permissionMode"));
        }
        var tools = "[,\\s]+(?![^(]*\\))"; // espaço dentro de Bash(git push *) não separa
        return !old.list("allowed-tools", tools).containsAll(now.list("allowed-tools", tools));
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    private static void requireComplete(ResourceReader.Contents contents) {
        if (!contents.complete()) {
            throw ApiException.rejected(
                    "INCOMPLETE",
                    "A pasta contém links, arquivos grandes demais ou em excesso e não será"
                            + " alterada pelo aplicativo.");
        }
    }

    private byte[] current(ResourceRef ref, String path, String baseHash) {
        var file =
                reader.exists(ref)
                        ? reader.read(ref).files().stream()
                                .filter(candidate -> candidate.path().equals(path))
                                .findFirst()
                                .orElse(null)
                        : null;
        var hash = file == null ? null : Hashes.sha256(file.content());
        if (hash == null ? baseHash != null : !hash.equals(baseHash)) {
            throw SafeWriter.changedOutside();
        }
        return file == null ? null : file.content();
    }

    /** O que o usuário precisa saber sobre o destino, conforme as regras de precedência. */
    private List<String> warnings(ResourceRef target) {
        var warnings = new ArrayList<String>();
        if (target.kind() == ResourceKind.SKILL
                && target.scope() == Scope.PROJECT
                && locations.personalAllowed()
                && reader.exists(target.at(Scope.USER, null))) {
            warnings.add(
                    "Você tem uma Skill pessoal com este nome, e é ela que o Claude Code vai usar.");
        }
        if (target.kind() == ResourceKind.SKILL && target.scope() == Scope.USER) {
            var names =
                    projects.all().stream()
                            .filter(project -> {
                                try {
                                    return reader.exists(target.at(Scope.PROJECT, project.id()));
                                } catch (ApiException e) {
                                    return false;
                                }
                            })
                            .map(project -> project.name())
                            .toList();
            if (!names.isEmpty()) {
                warnings.add(
                        "Vai prevalecer sobre a Skill de mesmo nome em: "
                                + String.join(", ", names)
                                + ".");
            }
        }
        return warnings;
    }
}
