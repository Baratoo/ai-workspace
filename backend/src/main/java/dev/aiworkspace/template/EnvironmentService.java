package dev.aiworkspace.template;

import dev.aiworkspace.change.ChangeService;
import dev.aiworkspace.change.ChangeService.Preview;
import dev.aiworkspace.change.Draft;
import dev.aiworkspace.change.FileChange;
import dev.aiworkspace.change.WritableRoots;
import dev.aiworkspace.claude.Scope;
import dev.aiworkspace.config.ConfigItems;
import dev.aiworkspace.project.ProjectService;
import dev.aiworkspace.resource.ResourceFile;
import dev.aiworkspace.resource.ResourceKind;
import dev.aiworkspace.resource.ResourceReader;
import dev.aiworkspace.resource.ResourceService;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.template.EnvironmentItem.Kind;
import dev.aiworkspace.workspace.SafeReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/** Lê o ambiente de um projeto em peças, compara e leva peças para outro projeto. */
@Service
class EnvironmentService {

    private final ProjectService projects;
    private final ResourceReader resources;
    private final ResourceService installer;
    private final ConfigItems config;
    private final ItemCodec codec;
    private final SafeReader reader;
    private final WritableRoots roots;
    private final ChangeService changes;

    EnvironmentService(
            ProjectService projects,
            ResourceReader resources,
            ResourceService installer,
            ConfigItems config,
            ItemCodec codec,
            SafeReader reader,
            WritableRoots roots,
            ChangeService changes) {
        this.projects = projects;
        this.resources = resources;
        this.installer = installer;
        this.config = config;
        this.codec = codec;
        this.reader = reader;
        this.roots = roots;
        this.changes = changes;
    }

    /**
     * @param item nulo quando não pode ser levada
     * @param problem o motivo, ou nulo
     */
    record Found(String id, Kind kind, String key, EnvironmentItem item, String problem) {

        static Found of(EnvironmentItem item) {
            return new Found(item.id(), item.kind(), item.key(), item, null);
        }

        static Found blocked(Kind kind, String key, String problem) {
            return new Found(kind + ":" + key, kind, key, null, problem);
        }
    }

    enum State {
        SAME,
        NEW,
        /** O destino tem outra versão. */
        CONFLICT,
        /** Só o destino tem. */
        EXTRA
    }

    /**
     * @param problem por que não pode ser levada do primeiro para o segundo, ou nulo
     */
    record Compared(String id, Kind kind, String key, String detail, State state, String problem) {}

    /** Só o escopo do projeto: o local e o pessoal são de quem está usando. */
    List<Found> read(String projectId) {
        projects.get(projectId);
        var found = new ArrayList<Found>();
        for (var key : List.of("CLAUDE.md", ".claude/CLAUDE.md")) {
            add(found, Kind.INSTRUCTIONS, key, projectId);
        }
        for (var kind : List.of(Kind.RULE, Kind.SKILL, Kind.AGENT)) {
            for (var ref : resources.list(projectId, ResourceKind.valueOf(kind.name()))) {
                add(found, kind, ref.path(), projectId);
            }
        }
        for (var piece : config.read(projectId)) {
            var kind = Kind.valueOf(piece.type().name());
            found.add(
                    piece.problem() == null
                            ? Found.of(new EnvironmentItem(kind, piece.key(), piece.content()))
                            : Found.blocked(kind, piece.key(), piece.problem()));
        }
        // A mesma regra ou o mesmo hook escrito duas vezes é uma peça só.
        var seen = new HashSet<String>();
        return found.stream().filter(item -> seen.add(item.id())).toList();
    }

    private void add(List<Found> found, Kind kind, String key, String projectId) {
        try {
            var files = currentFiles(new EnvironmentItem(kind, key, null), projectId);
            if (files != null) {
                var item = new EnvironmentItem(kind, key, ItemCodec.content(files));
                codec.requireValid(item);
                found.add(Found.of(item));
            }
        } catch (ApiException e) {
            found.add(Found.blocked(kind, key, e.getBody().getDetail()));
        }
    }

    /** Arquivos que o projeto tem no lugar desta peça; nulo se não há nada. */
    private List<ResourceFile> currentFiles(EnvironmentItem item, String projectId) {
        if (item.kind() == Kind.INSTRUCTIONS) {
            var root = projects.root(projectId);
            var content = reader.readBytes(root, item.key(), TextDocument.MAX_BYTES);
            if (content == null) {
                var known = reader.read(root, item.key(), TextDocument.MAX_BYTES);
                if (known.missing()) {
                    return null;
                }
                throw ApiException.rejected("READ_ONLY", known.problem());
            }
            return List.of(new ResourceFile("CLAUDE.md", content));
        }
        try {
            var contents = resources.read(ItemCodec.ref(item, projectId));
            if (!contents.complete()) {
                throw ApiException.rejected(
                        "INCOMPLETE",
                        "A pasta contém links, arquivos grandes demais ou em excesso.");
            }
            return contents.files();
        } catch (ApiException e) {
            if (e.code().equals("NOT_FOUND")) {
                return null;
            }
            throw e;
        }
    }

    State state(EnvironmentItem item, String projectId, ConfigItems.Workspace target) {
        JsonNode current;
        if (item.kind().isFile()) {
            try {
                var files = currentFiles(item, projectId);
                current = files == null ? null : ItemCodec.content(files);
            } catch (ApiException e) {
                return State.CONFLICT; // existe, mas não dá para comparar
            }
        } else {
            current = target.current(ItemCodec.type(item.kind()), item.key(), item.content());
        }
        if (current == null) {
            return State.NEW;
        }
        return ItemCodec.same(item.kind(), item.content(), current) ? State.SAME : State.CONFLICT;
    }

    List<Compared> compare(List<EnvironmentItem> items, String projectId) {
        var target = config.open(projectId);
        return items.stream()
                .map(item ->
                        new Compared(
                                item.id(),
                                item.kind(),
                                item.key(),
                                ItemCodec.detail(item),
                                state(item, projectId, target),
                                null))
                .toList();
    }

    /** O que levar de {@code from} para {@code to}, mais o que só {@code to} tem. */
    List<Compared> compare(String from, String to) {
        var target = config.open(to);
        var others = new LinkedHashMap<String, Found>();
        read(to).forEach(found -> others.put(found.id(), found));
        var result = new ArrayList<Compared>();
        for (var found : read(from)) {
            var other = others.remove(found.id());
            var state =
                    found.item() != null
                            ? state(found.item(), to, target)
                            : other == null ? State.NEW : State.CONFLICT;
            result.add(
                    new Compared(
                            found.id(),
                            found.kind(),
                            found.key(),
                            ItemCodec.detail(found.item()),
                            state,
                            found.problem()));
        }
        others.values()
                .forEach(other ->
                        result.add(
                                new Compared(
                                        other.id(),
                                        other.kind(),
                                        other.key(),
                                        ItemCodec.detail(other.item()),
                                        State.EXTRA,
                                        null)));
        return result;
    }

    Preview planCopy(String from, String to, List<String> ids, Set<String> replace) {
        if (from.equals(to)) {
            throw ApiException.rejected("INVALID_TARGET", "Escolha dois projetos diferentes.");
        }
        return plan(
                to,
                pick(from, ids),
                replace,
                "environment.copy",
                "Levar itens de " + projects.get(from).name());
    }

    /** As peças pedidas; falha se alguma sumiu ou não pode ser levada. */
    List<EnvironmentItem> pick(String projectId, List<String> ids) {
        var all = new LinkedHashMap<String, Found>();
        read(projectId).forEach(found -> all.put(found.id(), found));
        var result = new ArrayList<EnvironmentItem>();
        for (var id : new LinkedHashSet<>(ids)) {
            var found = all.get(id);
            if (found == null) {
                throw ApiException.conflict(
                        "CHANGED_OUTSIDE", "O projeto mudou. Atualize a lista e escolha de novo.");
            }
            if (found.item() == null) {
                throw ApiException.rejected(
                        "BLOCKED", found.key() + " não pode ser levado. " + found.problem());
            }
            result.add(found.item());
        }
        return result;
    }

    /**
     * @param replace peças em conflito que o usuário aceitou substituir; as demais são recusadas
     */
    Preview plan(
            String projectId,
            List<EnvironmentItem> items,
            Set<String> replace,
            String type,
            String title) {
        var target = config.open(projectId);
        var files = new ArrayList<FileChange>();
        var warnings = new LinkedHashSet<String>();
        var widens = false;
        for (var item : items) {
            codec.requireValid(item);
            var state = state(item, projectId, target);
            if (state == State.SAME) {
                continue;
            }
            if (state == State.CONFLICT && !replace.contains(item.id())) {
                throw ApiException.conflict(
                        "RESOURCE_EXISTS",
                        "O projeto já tem outra versão de " + item.key() + ". Nada foi alterado.");
            }
            if (item.kind() == Kind.INSTRUCTIONS) {
                files.add(instructions(item, projectId));
            } else if (item.kind().isFile()) {
                var ref = ItemCodec.ref(item, projectId);
                var content = ItemCodec.files(item);
                files.addAll(installer.changesTo(ref, content));
                warnings.addAll(ResourceService.attention(ref, content));
                widens |= installer.widens(ref, content);
            } else {
                var kind = ItemCodec.type(item.kind());
                target.put(kind, item.key(), item.content());
                warnings.addAll(ConfigItems.warnings(kind, item.key(), item.content()));
            }
        }
        files.addAll(target.changes());
        return changes.plan(
                Draft.of(type, projectId, title, files)
                        .warn(List.copyOf(warnings))
                        .widening(widens || target.widens())
                        .with(Map.of()));
    }

    private FileChange instructions(EnvironmentItem item, String projectId) {
        var before = currentFiles(item, projectId);
        return new FileChange(
                roots.of(Scope.PROJECT, projectId),
                item.key(),
                before == null ? null : before.getFirst().content(),
                ItemCodec.files(item).getFirst().content());
    }
}
