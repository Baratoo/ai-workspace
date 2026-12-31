package dev.aiworkspace.git;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Executa o Git instalado, só para leitura.
 *
 * <p>O ambiente é montado do zero: nada de rede, de perguntas, de hooks nem de gravação no
 * repositório. O que a configuração do repositório poderia executar é anulado por {@code
 * overrides}, que têm precedência sobre qualquer arquivo.
 */
@Component
public class GitRunner {

    private static final int MAX_OUTPUT = 16 * 1024 * 1024;
    private static final int TIMEOUT_SECONDS = 5;
    private static final List<String> INHERITED =
            List.of("SystemRoot", "TEMP", "TMP", "USERPROFILE", "HOME", "LANG");

    private final Semaphore permits = new Semaphore(4);
    private final Path executable;
    private final Path neutralFolder;

    GitRunner(
            @Value("${app.git-path}") String executable,
            @Value("${app.data-dir}") Path dataDirectory) {
        this.executable = executable.isBlank() ? null : Path.of(executable);
        this.neutralFolder = dataDirectory;
    }

    static final class GitFailure extends Exception {
        GitFailure(String reason) {
            super(reason);
        }
    }

    public boolean available() {
        return executable != null && executable.isAbsolute() && Files.isRegularFile(executable);
    }

    /** Versão instalada, ou nulo. */
    public String version() {
        if (!available()) {
            return null;
        }
        try {
            var text = new String(runOutsideRepository(List.of("version")).readAllBytes()).strip();
            return text.replaceFirst("^git version ", "");
        } catch (GitFailure | IOException e) {
            return null;
        }
    }

    /** Em uma pasta que não é repositório, para que nenhuma configuração de projeto seja lida. */
    InputStream runOutsideRepository(List<String> arguments) throws GitFailure {
        return run(neutralFolder, arguments, Map.of(), Map.of(), null);
    }

    InputStream runIn(
            Path folder,
            Path gitDirectory,
            Path commonDirectory,
            Path workTree,
            List<String> arguments,
            Map<String, String> overrides,
            byte[] input)
            throws GitFailure {
        // Com todos definidos, o Git não procura repositório, não relê commondir nem obedece a
        // core.worktree: usa exatamente o que foi inspecionado.
        return run(
                folder,
                arguments,
                Map.of(
                        "GIT_DIR", gitDirectory.toString(),
                        "GIT_COMMON_DIR", commonDirectory.toString(),
                        "GIT_WORK_TREE", workTree.toString()),
                overrides,
                input);
    }

    private InputStream run(
            Path folder,
            List<String> arguments,
            Map<String, String> location,
            Map<String, String> overrides,
            byte[] input)
            throws GitFailure {
        var command = new java.util.ArrayList<String>();
        command.add(executable.toString());
        command.add("--no-pager");
        command.addAll(arguments);
        var builder =
                new ProcessBuilder(command)
                        .directory(folder.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD);
        var environment = builder.environment();
        var inherited = new HashMap<String, String>();
        for (var name : INHERITED) {
            var value = System.getenv(name);
            if (value != null) {
                inherited.put(name, value);
            }
        }
        environment.clear();
        environment.putAll(inherited);
        environment.putAll(location);
        environment.put("GIT_CEILING_DIRECTORIES", String.valueOf(folder.getParent()));
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        environment.put("GIT_NO_LAZY_FETCH", "1");
        environment.put("GIT_ALLOW_PROTOCOL", "none");
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_LITERAL_PATHSPECS", "1"); // caminho é caminho, nunca padrão
        environment.put("GIT_NO_REPLACE_OBJECTS", "1");
        addOverrides(environment, overrides);

        try {
            if (!permits.tryAcquire(TIMEOUT_SECONDS * 4L, TimeUnit.SECONDS)) {
                throw new GitFailure("fila");
            }
            try {
                return execute(builder, input);
            } finally {
                permits.release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GitFailure("interrompido");
        } catch (IOException e) {
            throw new GitFailure("execução");
        }
    }

    private static InputStream execute(ProcessBuilder builder, byte[] input)
            throws IOException, InterruptedException, GitFailure {
        var process = builder.start();
        try {
            // Em outra linha: com muita entrada e muita saída, escrever antes de ler travaria.
            Thread.ofVirtual()
                    .start(() -> {
                        try (var stdin = process.getOutputStream()) {
                            if (input != null) {
                                stdin.write(input);
                            }
                        } catch (IOException e) {
                            // O Git terminou antes de ler tudo; a saída dirá o que houve.
                        }
                    });
            var output =
                    CompletableFuture.supplyAsync(
                            () -> {
                                try {
                                    return process.getInputStream().readNBytes(MAX_OUTPUT + 1);
                                } catch (IOException e) {
                                    return new byte[0];
                                }
                            },
                            task -> Thread.ofVirtual().start(task));
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new GitFailure("tempo");
            }
            if (process.exitValue() != 0) {
                throw new GitFailure("código " + process.exitValue());
            }
            var bytes = output.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (bytes.length > MAX_OUTPUT) {
                throw new GitFailure("tamanho");
            }
            return new ByteArrayInputStream(bytes);
        } catch (ExecutionException | TimeoutException e) {
            throw new GitFailure("saída");
        } finally {
            stop(process);
        }
    }

    /**
     * Encerra o Git que passou do tempo e o que ele iniciou.
     *
     * <p>Não faz nada se ele já terminou: o Windows reaproveita números de processo, e os
     * "descendentes" de um processo encerrado podem ser programas do usuário.
     */
    static void stop(Process process) {
        if (process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    /** Pelo ambiente, e não por {@code -c}, porque um nome de filtro pode conter "=". */
    private static void addOverrides(
            Map<String, String> environment, Map<String, String> overrides) {
        var index = 0;
        for (var override : overrides.entrySet()) {
            environment.put("GIT_CONFIG_KEY_" + index, override.getKey());
            environment.put("GIT_CONFIG_VALUE_" + index, override.getValue());
            index++;
        }
        environment.put("GIT_CONFIG_COUNT", String.valueOf(index));
    }
}
