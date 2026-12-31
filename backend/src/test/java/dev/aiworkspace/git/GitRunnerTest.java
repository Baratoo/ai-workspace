package dev.aiworkspace.git;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

@EnabledOnOs(OS.WINDOWS)
class GitRunnerTest {

    /**
     * O Windows reaproveita números de processo. Depois que um processo termina, os "descendentes"
     * dele podem ser programas do usuário, que nunca podem ser encerrados.
     */
    @Test
    void neverStopsAnythingAfterTheProcessFinished() throws Exception {
        var finished = start("/c", "start", "/b", "ping", "-n", "20", "127.0.0.1");
        finished.waitFor();
        var survivor = finished.descendants().findFirst().orElseThrow();
        try {
            GitRunner.stop(finished);
            assertThat(survivor.onExit()).failsWithin(1, TimeUnit.SECONDS);
        } finally {
            survivor.destroyForcibly();
        }
    }

    @Test
    void stopsTheWholeTreeWhileItIsRunning() throws Exception {
        var running = start("/c", "ping", "-n", "20", "127.0.0.1");
        ProcessHandle child = null;
        for (var attempt = 0; child == null && attempt < 50; attempt++) {
            Thread.sleep(100);
            child = running.descendants().findFirst().orElse(null);
        }
        GitRunner.stop(running);
        assertThat(running.waitFor(5, TimeUnit.SECONDS)).isTrue();
        assertThat(child).isNotNull();
        assertThat(child.onExit()).succeedsWithin(5, TimeUnit.SECONDS);
    }

    private static Process start(String... arguments) throws Exception {
        var command = new java.util.ArrayList<String>();
        command.add("cmd");
        command.add("/d");
        command.addAll(java.util.List.of(arguments));
        return new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
    }
}
