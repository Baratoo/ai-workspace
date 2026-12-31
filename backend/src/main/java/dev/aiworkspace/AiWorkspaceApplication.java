package dev.aiworkspace;

import dev.aiworkspace.shared.ApiToken;
import dev.aiworkspace.shared.DataCipher;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

/**
 * Processo filho da camada desktop.
 *
 * <p>Protocolo: as duas primeiras linhas do stdin são o token da API e a chave dos dados; ao ficar
 * pronto, o processo escreve {@code AIW_READY <porta>} no stdout; quando o stdin fecha, encerra de
 * forma limpa. Assim o backend nunca sobrevive ao aplicativo, mesmo que o Electron caia.
 */
@SpringBootApplication
public class AiWorkspaceApplication {

    static final String READY_PREFIX = "AIW_READY ";

    public static void main(String[] args) throws IOException {
        var stdin = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        var token = new ApiToken(stdin.readLine());
        var cipher = new DataCipher(stdin.readLine());

        var application = new SpringApplication(AiWorkspaceApplication.class);
        application.addInitializers(context -> {
            var beans = (GenericApplicationContext) context;
            beans.registerBean(ApiToken.class, () -> token);
            beans.registerBean(DataCipher.class, () -> cipher);
        });
        var context = application.run(args);

        System.out.println(
                READY_PREFIX + context.getEnvironment().getRequiredProperty("local.server.port"));
        System.out.flush();
        exitWhenClosed(stdin, context);
    }

    private static void exitWhenClosed(
            BufferedReader stdin, ConfigurableApplicationContext context) {
        try {
            while (stdin.readLine() != null) {
                // Nenhum comando é aceito depois dos segredos.
            }
        } catch (IOException ignored) {
            // Falha de leitura equivale ao fechamento do canal.
        }
        System.exit(SpringApplication.exit(context));
    }
}
