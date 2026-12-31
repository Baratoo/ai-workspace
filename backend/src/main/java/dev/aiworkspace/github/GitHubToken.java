package dev.aiworkspace.github;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Token da conta do GitHub durante uma única requisição.
 *
 * <p>Quem guarda o token é a camada desktop, que o envia no cabeçalho só nas rotas que precisam.
 * Aqui ele nunca é gravado, registrado em log nem devolvido.
 */
@Component
public class GitHubToken extends OncePerRequestFilter {

    static final String HEADER = "X-GitHub-Token";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    /** Nulo quando não há conta conectada. Outras threads precisam recebê-lo de quem as criou. */
    public static String current() {
        return CURRENT.get();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var token = request.getHeader(HEADER);
        // Fora deste formato, o valor poderia mexer nos cabeçalhos enviados ao GitHub.
        if (token != null && token.matches("[A-Za-z0-9_.-]{1,512}")) {
            CURRENT.set(token);
        }
        try {
            chain.doFilter(request, response);
        } finally {
            CURRENT.remove();
        }
    }
}
