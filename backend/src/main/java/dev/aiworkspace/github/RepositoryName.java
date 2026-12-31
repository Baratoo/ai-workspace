package dev.aiworkspace.github;

import dev.aiworkspace.shared.ApiException;
import java.util.Optional;
import java.util.regex.Pattern;

/** Dono e nome de um repositório do GitHub, já conferidos: podem entrar em um endereço. */
public record RepositoryName(String owner, String name) {

    private static final String OWNER = "[A-Za-z0-9](?:[A-Za-z0-9_-]{0,63})";
    private static final String NAME = "[A-Za-z0-9._-]{1,100}";

    /** As formas que o Git aceita: HTTPS, {@code ssh://} e {@code git@github.com:dono/nome}. */
    private static final Pattern REMOTE =
            Pattern.compile(
                    "(?i)(?:(?:https?|ssh|git)://(?:[^/@\\s]*@)?(?:www\\.|ssh\\.)?github\\.com(?::\\d+)?/"
                            + "|(?:[^/@:\\s]+@)?(?:ssh\\.)?github\\.com:/?)"
                            + "("
                            + OWNER
                            + ")/("
                            + NAME
                            + "?)(?:\\.git)?/?");

    public RepositoryName {
        if (!owner.matches(OWNER) || !name.matches(NAME) || name.matches("\\.+")) {
            throw ApiException.rejected("INVALID_REPOSITORY", "O nome do repositório é inválido.");
        }
    }

    static Optional<RepositoryName> ofRemote(String url) {
        var match = REMOTE.matcher(url.strip());
        return match.matches() && !match.group(2).matches("\\.+")
                ? Optional.of(new RepositoryName(match.group(1), match.group(2)))
                : Optional.empty();
    }

    String path() {
        return "/repos/" + owner + "/" + name;
    }
}
