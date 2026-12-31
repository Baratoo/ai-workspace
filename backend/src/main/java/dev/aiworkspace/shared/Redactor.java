package dev.aiworkspace.shared;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Esconde o que parece credencial antes de um texto sair do backend.
 *
 * <p>É heurístico: formatos desconhecidos podem passar. Por isso {@code env} e cabeçalhos nunca
 * chegam aqui; deles só saem os nomes.
 */
public final class Redactor {

    // Repetições têm teto: sem ele, um texto longo e hostil levaria minutos para ser analisado.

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

    /**
     * senha=valor, "token": "valor", --api-key valor. O que vem antes do nome não entra no padrão:
     * fica como está, e procurá-lo em cada posição custaria caro.
     */
    private static final Pattern NAMED_VALUE =
            Pattern.compile(
                    "(?i)((?:token|secret|passw(?:or)?d|senha|api[_-]?key|credential)[\\w-]{0,64}"
                            + "[\"']?\\s{0,20}[=: ]\\s{0,20})(\"[^\"]*\"|'[^']*'|[^\\s\"'&]+)");

    private static final Pattern URL_USER_INFO =
            Pattern.compile("(?i)([a-z][a-z0-9+.-]{0,30}://)[^/\\s@]+@");

    private static final Pattern LONG_RANDOM =
            Pattern.compile(
                    "\\b(?=[A-Za-z0-9+_-]{0,200}\\d)(?=[A-Za-z0-9+_-]{0,200}[A-Za-z])[A-Za-z0-9+_-]{32,}");

    private Redactor() {}

    public static boolean isSensitiveName(String name) {
        return SENSITIVE_NAME.matcher(name).matches();
    }

    /** Nome sensível recebendo um valor que não parece exemplo nem variável. */
    private static final Pattern ASSIGNED =
            Pattern.compile(
                    "(?i)(?:token|secret|passw(?:or)?d|senha|api[_-]?key|credential)[\\w-]{0,64}"
                            + "[\"']?\\s{0,20}[=:]\\s{0,20}[\"']?(?=[^\\s\"']{0,200}\\d)(?=[^\\s\"']{0,200}[a-z])"
                            + "[^\\s\"'$<{]{8,}");

    private static final Pattern BEARER =
            Pattern.compile(
                    "(?i)\\b(?:bearer|basic)\\s+(?=[^\\s\"']{0,200}\\d)[A-Za-z0-9+/_.=-]{16,}");

    /**
     * Linhas que parecem ter uma credencial, em texto livre. Mais tolerante que {@link #redact}:
     * ali esconder a mais não custa nada, aqui um engano impediria exportar uma instrução comum.
     */
    public static List<Integer> secretLines(String text) {
        var result = new java.util.ArrayList<Integer>();
        var lines = text.split("\n", -1);
        for (var index = 0; index < lines.length; index++) {
            var line = lines[index];
            var userInfo = URL_USER_INFO.matcher(line);
            if (KNOWN_TOKEN.matcher(line).find()
                    || ASSIGNED.matcher(line).find()
                    || BEARER.matcher(line).find()
                    || line.contains("PRIVATE KEY-----")
                    || (userInfo.find() && !userInfo.group().matches(".*[$<{].*"))) {
                result.add(index + 1);
            }
        }
        return result;
    }

    public static String redact(String text) {
        var result = URL_USER_INFO.matcher(text).replaceAll("$1" + HIDDEN + "@");
        result = AUTHORIZATION.matcher(result).replaceAll("$1 " + HIDDEN);
        result = NAMED_VALUE.matcher(result).replaceAll("$1" + HIDDEN);
        result = KNOWN_TOKEN.matcher(result).replaceAll(HIDDEN);
        return LONG_RANDOM.matcher(result).replaceAll(HIDDEN);
    }
}
