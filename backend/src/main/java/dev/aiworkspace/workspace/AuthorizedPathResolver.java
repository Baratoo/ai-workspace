package dev.aiworkspace.workspace;

import dev.aiworkspace.shared.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Único ponto que transforma texto em caminho do disco.
 *
 * <p>A decisão usa sempre o caminho real, depois de resolver links e junctions. Resta uma janela
 * entre a verificação e o uso, explorável só por quem já altera arquivos como o próprio usuário.
 */
@Component
public class AuthorizedPathResolver {

    /** Nomes que o Windows trata como dispositivo, mesmo com extensão (NUL.txt). */
    private static final Pattern DEVICE_NAME =
            Pattern.compile("(?i)(CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(COM|LPT)[0-9¹²³])(\\..*)?");

    public static boolean isDeviceName(String name) {
        return DEVICE_NAME.matcher(name).matches();
    }

    /** Valida uma pasta escolhida pelo usuário e devolve seu caminho real. */
    public Path resolveRoot(String rawPath) {
        try {
            if (rawPath.startsWith("\\\\") || rawPath.startsWith("//")) {
                throw ApiException.invalidDirectory("Pastas de rede não são aceitas.");
            }
            var path = Path.of(rawPath);
            if (!path.isAbsolute() || !Files.isDirectory(path)) {
                throw ApiException.invalidDirectory("Escolha uma pasta existente.");
            }
            var real = path.toRealPath();
            if (real.getNameCount() == 0) {
                throw ApiException.invalidDirectory(
                        "Escolha uma pasta específica, não a unidade inteira.");
            }
            if (real.toString().startsWith("\\\\")) {
                throw ApiException.invalidDirectory("Pastas de rede não são aceitas.");
            }
            return real;
        } catch (InvalidPathException | IOException e) {
            throw ApiException.invalidDirectory("Não foi possível acessar a pasta.");
        }
    }

    /** Arquivo comum escolhido pelo usuário no seletor nativo. */
    public Path resolveFile(String rawPath) {
        try {
            var path = Path.of(rawPath);
            if (!path.isAbsolute() || path.getParent() == null) {
                throw ApiException.accessDenied();
            }
            var folder = resolveRoot(path.getParent().toString());
            var file = folder.resolve(path.getFileName());
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw ApiException.accessDenied();
            }
            return file;
        } catch (InvalidPathException e) {
            throw ApiException.accessDenied();
        }
    }

    /** Resolve um caminho relativo garantindo que o destino real continue dentro da raiz. */
    public Path resolveInside(Path root, String relativePath) {
        try {
            // ':' abrange unidades (C:) e fluxos alternativos do NTFS (arquivo:fluxo).
            if (relativePath.indexOf(':') >= 0) {
                throw ApiException.accessDenied();
            }
            var relative = Path.of(relativePath);
            if (relative.isAbsolute()
                    || relative.getRoot() != null
                    || hasForbiddenSegment(relative)) {
                throw ApiException.accessDenied();
            }
            var realRoot = root.toRealPath();
            if (!realRoot.equals(root)) { // a raiz foi trocada por um link depois da autorização
                throw ApiException.accessDenied();
            }
            var target = realRoot.resolve(relative).toRealPath();
            if (!target.startsWith(realRoot)) {
                throw ApiException.accessDenied();
            }
            return target;
        } catch (NoSuchFileException e) {
            throw ApiException.notFound();
        } catch (InvalidPathException | IOException e) {
            throw ApiException.accessDenied();
        }
    }

    /**
     * Resolve um arquivo que pode ainda não existir. A pasta dele é criada se faltar, e o próprio
     * arquivo não pode ser um link.
     */
    public Path resolveForWrite(Path root, String relativePath) {
        try {
            var relative = Path.of(relativePath);
            if (relative.getNameCount() == 0
                    || relativePath.isEmpty()
                    || relativePath.indexOf(':') >= 0
                    || relative.getRoot() != null
                    || hasForbiddenSegment(relative)) {
                throw ApiException.accessDenied();
            }
            var folder = resolveInside(root, "");
            for (var segment : relative.getParent() == null ? Path.of("") : relative.getParent()) {
                var next = folder.resolve(segment);
                if (!Files.exists(next, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectory(next);
                }
                folder = resolveInside(root, root.relativize(next).toString());
            }
            var target = folder.resolve(relative.getFileName());
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                throw ApiException.accessDenied();
            }
            return target;
        } catch (InvalidPathException | IOException e) {
            throw ApiException.accessDenied();
        }
    }

    private static boolean hasForbiddenSegment(Path path) {
        for (var segment : path) {
            var name = segment.toString();
            if (name.equals("..") || DEVICE_NAME.matcher(name).matches()) {
                return true;
            }
        }
        return false;
    }
}
