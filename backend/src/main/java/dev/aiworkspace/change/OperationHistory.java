package dev.aiworkspace.change;

import dev.aiworkspace.shared.ApiException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Versões de um arquivo ou pasta, reconstruídas a partir das operações registradas. */
@Component
public class OperationHistory {

    private final OperationRepository operations;
    private final ObjectStore objects;

    OperationHistory(OperationRepository operations, ObjectStore objects) {
        this.operations = operations;
        this.objects = objects;
    }

    /** A versão é a que existia antes da operação. */
    public record Version(String operationId, String title, Instant createdAt) {}

    public List<Version> versions(Path root, String location) {
        return operations.touching(root.toString(), location).stream()
                .map(operation ->
                        new Version(operation.id(), operation.title(), operation.createdAt()))
                .toList();
    }

    /**
     * Desfaz, sobre {@code now}, da operação mais nova até a pedida, inclusive. Mudanças feitas
     * fora do aplicativo em arquivos que ele não tocou depois são mantidas.
     */
    public Map<String, byte[]> before(
            Path root, String location, String operationId, Map<String, byte[]> now) {
        var state = new LinkedHashMap<>(now);
        for (var operation : operations.touching(root.toString(), location)) {
            for (var file : operations.files(operation.id())) {
                if (!file.root().equals(root) || !isInside(location, file.path())) {
                    continue;
                }
                if (file.before() == null) {
                    state.remove(file.path());
                } else {
                    state.put(file.path(), objects.get(file.before()));
                }
            }
            if (operation.id().equals(operationId)) {
                return state;
            }
        }
        throw ApiException.notFound("Esta versão não está mais disponível.");
    }

    private static boolean isInside(String location, String path) {
        return path.equals(location) || path.startsWith(location + "/");
    }
}
