package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Lê arquivos de texto dentro de uma raiz permitida, com limite de tamanho. */
@Component
public class SafeReader {

    private static final int MAX_DEPTH = 5;
    private static final int MAX_FILES = 500;

    private final AuthorizedPathResolver resolver;
    private final DirectoryLister lister;

    SafeReader(AuthorizedPathResolver resolver, DirectoryLister lister) {
        this.resolver = resolver;
        this.lister = lister;
    }

    /** Resultado de uma leitura; {@code text} só existe quando {@code problem} é nulo. */
    public record Content(String text, String problem) {

        public boolean missing() {
            return text == null && problem == null;
        }
    }

    public Content read(Path root, String relativePath, int maxBytes) {
        try {
            var file = resolver.resolveInside(root, relativePath);
            if (!Files.isRegularFile(file)) {
                return new Content(null, null);
            }
            byte[] bytes;
            try (var stream = Files.newInputStream(file)) {
                bytes = stream.readNBytes(maxBytes + 1);
            }
            if (bytes.length > maxBytes) {
                return new Content(null, "Arquivo grande demais para ser lido.");
            }
            var text = new String(bytes, StandardCharsets.UTF_8);
            return new Content(text.startsWith("\uFEFF") ? text.substring(1) : text, null);
        } catch (ApiException e) {
            return e.code().equals("NOT_FOUND")
                    ? new Content(null, null)
                    : new Content(null, "Não foi lido: é um link para fora ou falta permissão.");
        } catch (IOException e) {
            return new Content(null, "Não foi possível ler o arquivo.");
        }
    }

    /** Conteúdo bruto; nulo se não existir, passar do limite ou não puder ser lido. */
    public byte[] readBytes(Path root, String relativePath, int maxBytes) {
        try {
            var file = resolver.resolveInside(root, relativePath);
            if (!Files.isRegularFile(file)) {
                return null;
            }
            try (var stream = Files.newInputStream(file)) {
                var bytes = stream.readNBytes(maxBytes + 1);
                return bytes.length > maxBytes ? null : bytes;
            }
        } catch (ApiException | IOException e) {
            return null;
        }
    }

    /** Itens de uma pasta; vazio se ela não existir ou não puder ser lida. */
    public List<DirectoryEntry> list(Path root, String relativePath) {
        try {
            return lister.list(root, relativePath).entries();
        } catch (ApiException e) {
            return List.of();
        }
    }

    /** Arquivos com a extensão dada, em qualquer subpasta, relativos a {@code folder}. */
    public List<String> findFiles(Path root, String folder, String extension) {
        var found = new ArrayList<String>();
        collect(root, folder, "", extension, 0, found);
        return found;
    }

    private void collect(
            Path root,
            String folder,
            String prefix,
            String extension,
            int depth,
            List<String> found) {
        for (var entry : list(root, folder + "/" + prefix)) {
            if (found.size() == MAX_FILES) {
                return;
            }
            var path = prefix + entry.name();
            if (entry.type() == DirectoryEntry.Type.DIRECTORY && depth < MAX_DEPTH) {
                collect(root, folder, path + "/", extension, depth + 1, found);
            } else if (entry.type() != DirectoryEntry.Type.DIRECTORY && path.endsWith(extension)) {
                found.add(path);
            }
        }
    }
}
