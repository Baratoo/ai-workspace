package dev.aiworkspace.template;

import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.resource.ResourceExporter;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Redactor;
import dev.aiworkspace.template.EnvironmentService.Compared;
import dev.aiworkspace.template.TemplateRepository.Row;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;

/** Guarda templates e os aplica. Nada chega a um projeto sem passar pela prévia. */
@Service
class TemplateService {

    private final TemplateRepository templates;
    private final EnvironmentService environment;
    private final ItemCodec codec;

    TemplateService(TemplateRepository templates, EnvironmentService environment, ItemCodec codec) {
        this.templates = templates;
        this.environment = environment;
        this.codec = codec;
    }

    record Summary(String id, String name, String description, int items, Instant updatedAt) {}

    List<Summary> list() {
        return templates.findAll().stream()
                .map(row ->
                        new Summary(
                                row.id(),
                                row.name(),
                                row.description(),
                                Template.read(row.content()).items().size(),
                                row.updatedAt()))
                .toList();
    }

    Template get(String id) {
        return Template.read(row(id).content());
    }

    /** Sem projeto, começa vazio. */
    String create(String name, String description, String projectId, List<String> items) {
        return insert(
                new Template(
                        name,
                        description,
                        projectId == null ? List.of() : environment.pick(projectId, items)));
    }

    void describe(String id, String name, String description) {
        update(id, template -> new Template(name, description, template.items()));
    }

    void addItems(String id, String projectId, List<String> items) {
        var picked = environment.pick(projectId, items);
        update(id, template -> template.with(picked));
    }

    void removeItems(String id, List<String> items) {
        update(id, template -> template.without(Set.copyOf(items)));
    }

    void delete(String id) {
        if (!templates.delete(id)) {
            throw missing();
        }
    }

    List<Compared> compare(String id, String projectId) {
        return environment.compare(get(id).items(), projectId);
    }

    Preview planApply(String id, String projectId, List<String> items, Set<String> replace) {
        var template = get(id);
        var chosen = template.items().stream().filter(item -> items.contains(item.id())).toList();
        if (chosen.size() != Set.copyOf(items).size()) {
            throw ApiException.conflict(
                    "CHANGED_OUTSIDE", "O template mudou. Atualize a lista e escolha de novo.");
        }
        return environment.plan(
                projectId,
                chosen,
                replace,
                "template.apply",
                "Aplicar template " + template.name());
    }

    // Arquivo
    // --------------------------------------------------------------------------------------

    void exportTo(String id, String destination) {
        var template = get(id);
        requireSafe(template);
        ResourceExporter.save(destination, template.write().getBytes(StandardCharsets.UTF_8));
    }

    String importFrom(String source) {
        var template = Template.read(read(source));
        requireSafe(template);
        return insert(template);
    }

    /** Vale na entrada e na saída: a regra de credenciais pode ter melhorado desde a criação. */
    private void requireSafe(Template template) {
        if (!Redactor.secretLines(template.name() + "\n" + template.description()).isEmpty()) {
            throw ApiException.rejected(
                    "HAS_SECRET", "O nome ou a descrição parece ter uma credencial.");
        }
        for (var item : template.items()) {
            try {
                codec.requireValid(item);
            } catch (ApiException e) {
                throw ApiException.rejected(
                        e.code(), Redactor.redact(item.key()) + ": " + e.getBody().getDetail());
            }
        }
    }

    private static String read(String source) {
        try {
            var file = Path.of(source);
            if (!file.isAbsolute() || source.startsWith("\\\\") || !Files.isRegularFile(file)) {
                throw ApiException.accessDenied();
            }
            byte[] content;
            try (var stream = Files.newInputStream(file)) {
                content = stream.readNBytes(Template.MAX_BYTES + 1);
            }
            if (content.length > Template.MAX_BYTES) {
                throw ApiException.rejected("TOO_LARGE", "O arquivo passa do limite de 4 MB.");
            }
            var text = new String(content, StandardCharsets.UTF_8);
            if (!Arrays.equals(text.getBytes(StandardCharsets.UTF_8), content)) {
                throw ApiException.rejected("INVALID_TEMPLATE", "O arquivo não está em UTF-8.");
            }
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (IOException | InvalidPathException e) {
            throw ApiException.accessDenied();
        }
    }

    // Banco
    // ----------------------------------------------------------------------------------------

    private String insert(Template template) {
        var id = UUID.randomUUID().toString();
        var now = Instant.now();
        templates.save(
                new Row(id, template.name(), template.description(), template.write(), now, now));
        return id;
    }

    private synchronized void update(String id, UnaryOperator<Template> change) {
        var row = row(id);
        var template = change.apply(Template.read(row.content()));
        templates.save(
                new Row(
                        id,
                        template.name(),
                        template.description(),
                        template.write(),
                        row.createdAt(),
                        Instant.now()));
    }

    private Row row(String id) {
        return templates.find(id).orElseThrow(TemplateService::missing);
    }

    private static ApiException missing() {
        return ApiException.notFound("Template não encontrado. Ele pode ter sido apagado.");
    }
}
