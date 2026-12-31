package dev.aiworkspace.change;

import dev.aiworkspace.change.OperationRepository.StoredFile;
import dev.aiworkspace.shared.ApiException;
import dev.aiworkspace.shared.Hashes;
import dev.aiworkspace.shared.JsonText;
import dev.aiworkspace.shared.Redactor;
import dev.aiworkspace.shared.TextDocument;
import dev.aiworkspace.workspace.SafeWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Único caminho para gravar recursos do Claude Code: prévia, confirmação, gravação e registro.
 *
 * <p>Só é gravado o que a prévia mostrou. Se um arquivo falhar, os anteriores voltam ao que eram.
 */
@Service
public class ChangeService {

    private static final int MAX_PENDING = 20;
    private static final int MAX_PREVIEW = 256 * 1024;

    private final SafeWriter writer;
    private final ObjectStore objects;
    private final OperationRepository operations;
    private final WritableRoots roots;
    private final List<ChangeListener> listeners;
    private final List<WideningCheck> widening;
    private final TransactionTemplate transaction;

    private record Pending(Draft draft, String fingerprint, String undoOf) {}

    private final Map<String, Pending> pending =
            new LinkedHashMap<>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Pending> eldest) {
                    return size() > MAX_PENDING;
                }
            };

    ChangeService(
            SafeWriter writer,
            ObjectStore objects,
            OperationRepository operations,
            WritableRoots roots,
            List<ChangeListener> listeners,
            List<WideningCheck> widening,
            TransactionTemplate transaction) {
        this.writer = writer;
        this.objects = objects;
        this.operations = operations;
        this.roots = roots;
        this.listeners = listeners;
        this.widening = widening;
        this.transaction = transaction;
    }

    public enum Action {
        CREATE,
        UPDATE,
        DELETE
    }

    /** Textos nulos quando não existem ou não dá para mostrar; segredos de JSON já ocultos. */
    public record PreviewFile(
            String path, Action action, String before, String after, boolean readable) {}

    /** Com {@code widens}, a interface pede uma confirmação própria. */
    public record Preview(
            String id,
            String title,
            List<String> warnings,
            boolean widens,
            String fingerprint,
            List<PreviewFile> files) {}

    public Preview plan(Draft draft) {
        return plan(draft, null);
    }

    private Preview plan(Draft draft, String undoOf) {
        var files = draft.files().stream().filter(FileChange::changes).sorted(ORDER).toList();
        if (files.isEmpty()) {
            throw ApiException.rejected("NO_CHANGES", "Não há nada para alterar.");
        }
        files.stream().map(FileChange::root).distinct().forEach(roots::requireWritable);
        var ready =
                new Draft(
                        draft.type(),
                        draft.projectId(),
                        draft.title(),
                        files,
                        draft.warnings(),
                        draft.meta());
        var id = UUID.randomUUID().toString();
        var fingerprint = fingerprint(files);
        synchronized (pending) {
            pending.put(id, new Pending(ready, fingerprint, undoOf));
        }
        return new Preview(
                id,
                ready.title(),
                ready.warnings(),
                files.stream()
                        .anyMatch(file -> widening.stream().anyMatch(check -> check.widens(file))),
                fingerprint,
                files.stream().map(ChangeService::preview).toList());
    }

    /** Devolve o ID da operação registrada. */
    public synchronized String apply(String id, String fingerprint) {
        Pending change;
        synchronized (pending) {
            change = pending.get(id);
        }
        if (change == null || !change.fingerprint().equals(fingerprint)) {
            throw ApiException.conflict(
                    "PREVIEW_EXPIRED", "Esta prévia expirou. Revise as alterações de novo.");
        }
        var draft = change.draft();
        draft.files().stream().map(FileChange::root).distinct().forEach(roots::requireWritable);
        var operation = UUID.randomUUID().toString();
        // Guardado antes de tocar nos arquivos: se o cofre falhar, nada muda.
        var stored =
                draft.files().stream()
                        .map(file ->
                                new StoredFile(
                                        file.root(),
                                        file.path(),
                                        store(file.before()),
                                        store(file.after())))
                        .toList();
        operations.insertPending(operation, draft, stored);
        var done = new ArrayList<FileChange>();
        try {
            for (var file : draft.files()) {
                write(file);
                done.add(file);
            }
            transaction.executeWithoutResult(status -> {
                operations.markDone(operation);
                if (change.undoOf() == null) {
                    listeners.forEach(listener -> listener.applied(draft));
                } else {
                    operations.markUndone(change.undoOf());
                    listeners.forEach(listener -> listener.undone(draft));
                }
            });
        } catch (RuntimeException e) {
            rollBack(operation, done, e);
            throw e;
        }
        synchronized (pending) {
            pending.remove(id);
        }
        return operation;
    }

    /** Prévia de voltar ao que era. A gravação confere se os arquivos continuam como ficaram. */
    public Preview planUndo(String operationId) {
        var operation =
                operations
                        .findById(operationId)
                        .orElseThrow(() -> ApiException.notFound("Operação não encontrada."));
        if (operation.undoneAt() != null) {
            throw ApiException.conflict("ALREADY_UNDONE", "Esta operação já foi desfeita.");
        }
        var files =
                operations.files(operationId).stream()
                        .map(file ->
                                new FileChange(
                                        file.root(),
                                        file.path(),
                                        load(file.after()),
                                        load(file.before())))
                        .toList();
        if (files.isEmpty()) {
            throw ApiException.rejected(
                    "NOT_UNDOABLE", "Esta operação não pode ser desfeita aqui.");
        }
        return plan(
                new Draft(
                        operation.type(),
                        operation.projectId(),
                        "Desfazer: " + operation.title(),
                        files,
                        List.of(),
                        operation.meta()),
                operationId);
    }

    /** Diferenças de uma operação já feita, como na prévia dela. */
    List<PreviewFile> files(String operationId) {
        return operations.files(operationId).stream()
                .map(file ->
                        preview(
                                new FileChange(
                                        file.root(),
                                        file.path(),
                                        load(file.before()),
                                        load(file.after()))))
                .toList();
    }

    /**
     * Termina o que uma queda do aplicativo deixou pela metade: cada arquivo já gravado volta ao
     * que era. O que mudou por fora depois não é tocado, e o original continua no histórico.
     */
    synchronized void recover() {
        for (var operation : operations.pending()) {
            var recovered = true;
            for (var file : operations.files(operation.id()).reversed()) {
                try {
                    recovered &= recover(file);
                } catch (RuntimeException e) { // pasta retirada, link ou original ilegível
                    recovered = false;
                }
            }
            operations.markInterrupted(operation.id(), recovered);
            LoggerFactory.getLogger(ChangeService.class)
                    .warn("Operação interrompida; voltou ao que era: {}", recovered);
        }
    }

    private boolean recover(StoredFile file) {
        roots.requireWritable(file.root());
        var before = load(file.before());
        if (writer.matches(file.root(), file.path(), hash(before))) {
            return true; // a queda foi antes deste arquivo
        }
        var after = load(file.after());
        if (!writer.matches(file.root(), file.path(), hash(after))) {
            return false;
        }
        write(new FileChange(file.root(), file.path(), after, before));
        return true;
    }

    private static String hash(byte[] content) {
        return content == null ? null : Hashes.sha256(content);
    }

    /** Registra algo que o aplicativo fez por outro caminho, sem conteúdo para desfazer. */
    public void record(Draft draft) {
        operations.insert(UUID.randomUUID().toString(), draft, List.of());
    }

    private void write(FileChange file) {
        var expected = hash(file.before());
        if (file.after() == null) {
            writer.delete(file.root(), file.path(), expected);
        } else {
            writer.write(file.root(), file.path(), file.after(), expected, current -> {});
        }
    }

    private void rollBack(String operation, List<FileChange> done, RuntimeException cause) {
        var failed = new ArrayList<String>();
        for (var file : done.reversed()) {
            try {
                write(file.reversed());
            } catch (RuntimeException e) {
                failed.add(file.path());
            }
        }
        if (failed.isEmpty()) {
            operations.delete(operation);
        } else {
            operations.markInterrupted(operation, false); // guarda os originais no histórico
            LoggerFactory.getLogger(ChangeService.class)
                    .error("Alteração interrompida sem poder voltar {} arquivos", failed.size());
            var error =
                    new ApiException(
                            HttpStatus.INTERNAL_SERVER_ERROR,
                            "PARTIAL",
                            "A alteração falhou e estes arquivos mudaram por fora antes de voltar"
                                    + " ao que eram: "
                                    + String.join(", ", failed)
                                    + ".");
            error.addSuppressed(cause);
            throw error;
        }
    }

    private String store(byte[] content) {
        return content == null ? null : objects.put(content);
    }

    private byte[] load(String name) {
        return name == null ? null : objects.get(name);
    }

    /**
     * SKILL.md aparece por último e some primeiro: o Claude Code nunca vê uma Skill sem os arquivos
     * dela.
     */
    private static final Comparator<FileChange> ORDER =
            Comparator.comparingInt(file -> {
                var entry = file.path().endsWith("SKILL.md");
                if (file.after() == null) {
                    return entry ? 0 : 1;
                }
                return entry ? 3 : 2;
            });

    private static String fingerprint(List<FileChange> files) {
        var text = new StringBuilder();
        for (var file : files) {
            text.append(file.root()).append('\0').append(file.path()).append('\0');
            text.append(file.before() == null ? "-" : Hashes.sha256(file.before())).append('\0');
            text.append(file.after() == null ? "-" : Hashes.sha256(file.after())).append('\n');
        }
        return Hashes.sha256(text.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static PreviewFile preview(FileChange file) {
        var action =
                file.before() == null
                        ? Action.CREATE
                        : file.after() == null ? Action.DELETE : Action.UPDATE;
        var before = text(file.path(), file.before());
        var after = text(file.path(), file.after());
        var readable =
                (file.before() == null || before != null)
                        && (file.after() == null || after != null);
        return new PreviewFile(
                file.path(), action, readable ? before : null, readable ? after : null, readable);
    }

    private static String text(String path, byte[] content) {
        if (content == null || content.length > MAX_PREVIEW) {
            return null;
        }
        var document = TextDocument.decode(content);
        if (document.text().isEmpty() && document.problem() != null) {
            return null;
        }
        return path.endsWith(".json") ? maskJson(document.text()) : document.text();
    }

    /** Em arquivos de configuração, valores que podem ser credenciais não vão para a tela. */
    public static String maskJson(String text) {
        try {
            return JsonText.parse(text)
                    .mask(
                            (parent, key) ->
                                    parent.equals("env")
                                            || parent.equals("headers")
                                            || (Redactor.isSensitiveName(key)
                                                    && !key.equals("allowedEnvVars")),
                            Redactor::redact);
        } catch (ApiException e) {
            return Redactor.redact(text);
        }
    }
}
