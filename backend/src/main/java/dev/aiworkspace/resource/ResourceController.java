package dev.aiworkspace.resource;

import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.OperationHistory.Version;
import dev.aiworkspace.claude.FrontMatter;
import dev.aiworkspace.claude.FrontMatterEditor;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.project.Project;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.resource.ResourceReader.Entry;
import dev.aiworkspace.resource.ResourceReader.FileContent;
import dev.aiworkspace.resource.SkillUpdateService.Update;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Leitura e preparo de mudanças. Toda rota {@code plan} devolve uma prévia para confirmar. */
@RestController
@RequestMapping("/api/resources")
class ResourceController {

    private final ResourceReader reader;
    private final ResourceService service;
    private final SkillUpdateService updates;
    private final ResourceExporter exporter;
    private final LabelRepository labels;
    private final ProjectService projects;

    ResourceController(
            ResourceReader reader,
            ResourceService service,
            SkillUpdateService updates,
            ResourceExporter exporter,
            LabelRepository labels,
            ProjectService projects) {
        this.reader = reader;
        this.service = service;
        this.updates = updates;
        this.exporter = exporter;
        this.labels = labels;
        this.projects = projects;
    }

    /**
     * @param fingerprint iguais significam cópias idênticas
     */
    record Item(
            ResourceKind kind,
            Scope scope,
            String projectId,
            String projectName,
            String path,
            String name,
            String description,
            String fingerprint,
            List<String> labels,
            boolean imported) {}

    /**
     * @param modified os arquivos não são mais os que vieram do GitHub
     */
    record Origin(String url, String commit, Instant installedAt, boolean modified) {}

    record Details(
            String name,
            String description,
            List<Entry> files,
            boolean complete,
            List<ResourceInspector.Finding> findings,
            Origin origin,
            Map<?, ?> fields) {}

    @GetMapping
    List<Item> findAll(@RequestParam ResourceKind kind) {
        var names = projects.all().stream().collect(Collectors.toMap(Project::id, Project::name));
        var known = labels.find(kind);
        return reader.findAll(kind).stream()
                .map(item -> {
                    var ref = item.ref();
                    return new Item(
                            kind,
                            ref.scope(),
                            ref.projectId(),
                            names.get(ref.projectId()),
                            ref.path(),
                            item.name(),
                            item.description(),
                            item.fingerprint(),
                            known.getOrDefault(item.name().toLowerCase(Locale.ROOT), List.of()),
                            service.origin(ref) != null);
                })
                .toList();
    }

    @GetMapping("/details")
    Details details(
            @RequestParam ResourceKind kind,
            @RequestParam Scope scope,
            @RequestParam(required = false) String projectId,
            @RequestParam String path) {
        var ref = new ResourceRef(kind, scope, projectId, path);
        var contents = reader.read(ref);
        var header = ResourceReader.header(ref, contents.files());
        var origin = service.origin(ref);
        return new Details(
                reader.summarize(ref).name(),
                header.text("description"),
                contents.entries(),
                contents.complete(),
                ResourceInspector.inspect(contents.files(), ref.entry()).stream()
                        .filter(finding ->
                                kind == ResourceKind.SKILL || !finding.code().equals("NO_LICENSE"))
                        .toList(),
                origin == null
                        ? null
                        : new Origin(
                                origin.sourceUrl(),
                                origin.commit(),
                                origin.installedAt(),
                                !contents.complete()
                                        || !ResourceFile.fingerprint(contents.files())
                                                .equals(origin.fingerprint())),
                header.fields());
    }

    @GetMapping("/file")
    FileContent file(
            @RequestParam ResourceKind kind,
            @RequestParam Scope scope,
            @RequestParam(required = false) String projectId,
            @RequestParam String path,
            @RequestParam String file) {
        return reader.file(new ResourceRef(kind, scope, projectId, path), file);
    }

    @GetMapping("/versions")
    List<Version> versions(
            @RequestParam ResourceKind kind,
            @RequestParam Scope scope,
            @RequestParam(required = false) String projectId,
            @RequestParam String path) {
        return service.versions(new ResourceRef(kind, scope, projectId, path));
    }

    @PostMapping("/create")
    Preview planCreate(@Valid @RequestBody CreateRequest request) {
        return service.planCreate(request.ref(), request.text());
    }

    @PostMapping("/save")
    Preview planSave(@Valid @RequestBody SaveRequest request) {
        return service.planSave(request.ref(), request.file(), request.text(), request.baseHash());
    }

    @PostMapping("/delete-file")
    Preview planDeleteFile(@Valid @RequestBody DeleteFileRequest request) {
        return service.planDeleteFile(request.ref(), request.file(), request.baseHash());
    }

    @PostMapping("/copy")
    Preview planCopy(@Valid @RequestBody CopyRequest request) {
        return service.planCopy(
                request.ref(),
                request.scope(),
                request.projectId(),
                Boolean.TRUE.equals(request.replace()));
    }

    @PostMapping("/remove")
    Preview planRemove(@Valid @RequestBody RefRequest request) {
        return service.planRemove(request.ref());
    }

    @PostMapping("/restore")
    Preview planRestore(@Valid @RequestBody RestoreRequest request) {
        return service.planRestore(request.ref(), request.operationId());
    }

    @PostMapping("/update-check")
    Update checkUpdate(@Valid @RequestBody RefRequest request) {
        return updates.check(request.ref());
    }

    @PostMapping("/update")
    Preview planUpdate(@Valid @RequestBody RefRequest request) {
        return updates.planUpdate(request.ref());
    }

    /** Só a camada desktop chama, após o diálogo nativo de salvar. */
    @PostMapping("/export")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void export(@Valid @RequestBody ExportRequest request) {
        exporter.export(request.ref(), request.destination());
    }

    @PutMapping("/labels")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void label(@Valid @RequestBody LabelRequest request) {
        labels.replace(request.kind(), request.name(), request.labels());
    }

    /** Altera campos do cabeçalho em um texto que ainda está no editor. Não toca no disco. */
    @PostMapping("/header")
    Header header(@Valid @RequestBody HeaderRequest request) {
        var text = request.text().replace("\r\n", "\n");
        if (request.changes() != null) {
            for (var change : request.changes().entrySet()) {
                text = FrontMatterEditor.set(text, change.getKey(), change.getValue());
            }
        }
        var header = FrontMatter.parse(text);
        return new Header(text, header.fields(), header.valid());
    }

    record Header(String text, Map<?, ?> fields, boolean valid) {}

    record HeaderRequest(@NotNull @Size(max = 600_000) String text, Map<String, Object> changes) {}

    record RefRequest(@NotNull ResourceRef ref) {}

    record CreateRequest(@NotNull ResourceRef ref, @NotNull String text) {}

    record SaveRequest(
            @NotNull ResourceRef ref,
            @NotBlank String file,
            @NotNull String text,
            String baseHash) {}

    record DeleteFileRequest(
            @NotNull ResourceRef ref, @NotBlank String file, @NotBlank String baseHash) {}

    record CopyRequest(
            @NotNull ResourceRef ref, @NotNull Scope scope, String projectId, Boolean replace) {}

    record RestoreRequest(@NotNull ResourceRef ref, @NotBlank String operationId) {}

    record ExportRequest(@NotNull ResourceRef ref, @NotBlank String destination) {}

    record LabelRequest(
            @NotNull ResourceKind kind,
            @NotBlank @Size(max = 200) String name,
            @NotNull @Size(max = 20) List<@NotBlank @Size(max = 40) String> labels) {}
}
