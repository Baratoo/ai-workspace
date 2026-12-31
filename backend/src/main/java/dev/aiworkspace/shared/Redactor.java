package dev.aiworkspace.shared;

import java.util.regex.Pattern;

/**
 * Esconde o que parece credencial antes de um texto sair do backend.
 *
 * <p>É heurístico: formatos desconhecidos podem passar. Por isso {@code env} e cabeçalhos nunca
 * chegam aqui; deles só saem os nomes.
 */
public final class Redactor {

    public static final String HIDDEN = "•••";

    private static final Pattern SENSITIVE_NAME =
            Pattern.compile(
                    "(?i).*(token|secret|passw|senha|credential|api_?-?key|auth|bearer|cookie).*");

    /** Prefixos públicos de credenciais conhecidas. */
    private static final Pattern KNOWN_TOKEN =
            Pattern.compile(
                    "\\b(sk-|sk_|rk_|pk_|gh[pousr]_|github_pat_|glpat-|xox[a-z]-|AKIA|ASIA|AIza|eyJ)"
                            + "[A-Za-z0-9_\\-.]{8,}");

    private static final Pattern AUTHORIZATION =
            Pattern.compile("(?i)\\b(bearer|basic)\\s+[^\\s\"']+");

    /** senha=valor, "token": "valor", --api-key valor. */
    private static final Pattern NAMED_VALUE =
            Pattern.compile(
                    "(?i)([\\w-]*(?:token|secret|passw(?:or)?d|senha|api[_-]?key|credential)[\\w-]*"
                            + "[\"']?\\s*[=: ]\\s*)(\"[^\"]*\"|'[^']*'|[^\\s\"'&]+)");

    private static final Pattern URL_USER_INFO =
            Pattern.compile("(?i)([a-z][a-z0-9+.-]*://)[^/\\s@]+@");

    private static final Pattern LONG_RANDOM =
            Pattern.compile(
                    "\\b(?=[A-Za-z0-9+_-]*\\d)(?=[A-Za-z0-9+_-]*[A-Za-z])[A-Za-z0-9+_-]{32,}");

    private Redactor() {}

    public static boolean isSensitiveName(String name) {
        return SENSITIVE_NAME.matcher(name).matches();
    }

    public static String redact(String text) {
        var result = URL_USER_INFO.matcher(text).replaceAll("$1" + HIDDEN + "@");
        result = AUTHORIZATION.matcher(result).replaceAll("$1 " + HIDDEN);
        result = NAMED_VALUE.matcher(result).replaceAll("$1" + HIDDEN);
        result = KNOWN_TOKEN.matcher(result).replaceAll(HIDDEN);
        return LONG_RANDOM.matcher(result).replaceAll(HIDDEN);
    }
}
