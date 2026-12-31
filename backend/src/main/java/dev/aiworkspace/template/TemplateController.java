package dev.aiworkspace.template;

import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.template.EnvironmentItem.Kind;
import dev.aiworkspace.template.EnvironmentService.Compared;
import dev.aiworkspace.template.TemplateService.Summary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TemplateController {

    private final TemplateService templates;
    private final EnvironmentService environment;

    TemplateController(TemplateService templates, EnvironmentService environment) {
        this.templates = templates;
        this.environment = environment;
    }

    /**
     * @param problem por que não pode ser levado, ou nulo
     */
    record Item(String id, Kind kind, String key, String detail, String problem) {}

    record Details(String id, String name, String description, List<Item> items) {}

    @GetMapping("/api/templates")
    List<Summary> list() {
        return templates.list();
    }

    @GetMapping("/api/templates/{id}")
    Details get(@PathVariable String id) {
        var template = templates.get(id);
        return new Details(
                id,
                template.name(),
                template.description(),
                template.items().stream()
                        .map(item ->
                                new Item(
                                        item.id(),
                                        item.kind(),
                                        item.key(),
                                        ItemCodec.detail(item),
                                        null))
                        .toList());
    }

    @PostMapping("/api/templates")
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@Valid @RequestBody CreateRequest request) {
        return new Created(
                templates.create(
                        request.name(),
                        request.description(),
                        request.projectId(),
                        request.items() == null ? List.of() : request.items()));
    }

    @PutMapping("/api/templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void describe(@PathVariable String id, @Valid @RequestBody DescribeRequest request) {
        templates.describe(id, request.name(), request.description());
    }

    @DeleteMapping("/api/templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) {
        templates.delete(id);
    }

    @PostMapping("/api/templates/{id}/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addItems(@PathVariable String id, @Valid @RequestBody AddRequest request) {
        templates.addItems(id, request.projectId(), request.items());
    }

    @PostMapping("/api/templates/{id}/items/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeItems(@PathVariable String id, @Valid @RequestBody ItemsRequest request) {
        templates.removeItems(id, request.items());
    }

    @GetMapping("/api/templates/{id}/compare")
    List<Compared> compare(@PathVariable String id, @RequestParam String projectId) {
        return templates.compare(id, projectId);
    }

    @PostMapping("/api/templates/{id}/apply")
    Preview planApply(@PathVariable String id, @Valid @RequestBody ApplyRequest request) {
        return templates.planApply(id, request.projectId(), request.items(), request.replaced());
    }

    /** Só a camada desktop chama, após o diálogo nativo de salvar. */
    @PostMapping("/api/templates/{id}/export")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void export(@PathVariable String id, @Valid @RequestBody ExportRequest request) {
        templates.exportTo(id, request.destination());
    }

    /** Só a camada desktop chama, após o diálogo nativo de abrir. */
    @PostMapping("/api/templates/import")
    @ResponseStatus(HttpStatus.CREATED)
    Created importFile(@Valid @RequestBody ImportRequest request) {
        return new Created(templates.importFrom(request.path()));
    }

    @GetMapping("/api/environment")
    List<Item> environment(@RequestParam String projectId) {
        return environment.read(projectId).stream()
                .map(found ->
                        new Item(
                                found.id(),
                                found.kind(),
                                found.key(),
                                ItemCodec.detail(found.item()),
                                found.problem()))
                .toList();
    }

    @GetMapping("/api/environment/compare")
    List<Compared> compareProjects(@RequestParam String from, @RequestParam String to) {
        return environment.compare(from, to);
    }

    @PostMapping("/api/environment/copy")
    Preview planCopy(@Valid @RequestBody CopyRequest request) {
        return environment.planCopy(
                request.from(),
                request.to(),
                request.items(),
                request.replace() == null ? Set.of() : request.replace());
    }

    record Created(String id) {}

    record CreateRequest(
            @NotNull String name, String description, String projectId, List<String> items) {}

    record DescribeRequest(@NotNull String name, String description) {}

    record AddRequest(@NotBlank String projectId, @NotNull @Size(min = 1) List<String> items) {}

    record ItemsRequest(@NotNull @Size(min = 1) List<String> items) {}

    record ApplyRequest(
            @NotBlank String projectId,
            @NotNull @Size(min = 1) List<String> items,
            Set<String> replace) {

        Set<String> replaced() {
            return replace == null ? Set.of() : replace;
        }
    }

    record CopyRequest(
            @NotBlank String from,
            @NotBlank String to,
            @NotNull @Size(min = 1) List<String> items,
            Set<String> replace) {}

    record ExportRequest(@NotBlank String destination) {}

    record ImportRequest(@NotBlank String path) {}
}
