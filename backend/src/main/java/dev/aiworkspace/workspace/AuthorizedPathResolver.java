package dev.aiworkspace.workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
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
class AuthorizedPathResolver {

    /** Nomes que o Windows trata como dispositivo, mesmo com extensão (NUL.txt). */
    private static final Pattern DEVICE_NAME =
            Pattern.compile("(?i)(CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(COM|LPT)[0-9¹²³])(\\..*)?");

    /** Valida uma pasta escolhida pelo usuário e devolve seu caminho real. */
    Path resolveRoot(String rawPath) {
        try {
            if (rawPath.startsWith("\\\\") || rawPath.startsWith("//")) {
                throw WorkspaceException.invalidDirectory("Pastas de rede não são aceitas.");
            }
            var path = Path.of(rawPath);
            if (!path.isAbsolute() || !Files.isDirectory(path)) {
                throw WorkspaceException.invalidDirectory("Escolha uma pasta existente.");
            }
            var real = path.toRealPath();
            if (real.getNameCount() == 0) {
                throw WorkspaceException.invalidDirectory(
                        "Escolha uma pasta específica, não a unidade inteira.");
            }
            if (real.toString().startsWith("\\\\")) {
                throw WorkspaceException.invalidDirectory("Pastas de rede não são aceitas.");
            }
            return real;
        } catch (InvalidPathException | IOException e) {
            throw WorkspaceException.invalidDirectory("Não foi possível acessar a pasta.");
        }
    }

    /** Resolve um caminho relativo garantindo que o destino real continue dentro da raiz. */
    Path resolveInside(Path root, String relativePath) {
        try {
            // ':' abrange unidades (C:) e fluxos alternativos do NTFS (arquivo:fluxo).
            if (relativePath.indexOf(':') >= 0) {
                throw WorkspaceException.accessDenied();
            }
            var relative = Path.of(relativePath);
            if (relative.isAbsolute()
                    || relative.getRoot() != null
                    || hasForbiddenSegment(relative)) {
                throw WorkspaceException.accessDenied();
            }
            var realRoot = root.toRealPath();
            if (!realRoot.equals(root)) { // a raiz foi trocada por um link depois da autorização
                throw WorkspaceException.accessDenied();
            }
            var target = realRoot.resolve(relative).toRealPath();
            if (!target.startsWith(realRoot)) {
                throw WorkspaceException.accessDenied();
            }
            return target;
        } catch (NoSuchFileException e) {
            throw WorkspaceException.notFound();
        } catch (InvalidPathException | IOException e) {
            throw WorkspaceException.accessDenied();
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
