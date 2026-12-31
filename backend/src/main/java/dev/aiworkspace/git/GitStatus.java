package dev.aiworkspace.git;

import java.time.Instant;
import java.util.List;

/**
 * @param branch nulo quando o repositório está em um commit sem branch
 * @param commit nulo quando ainda não há commits
 * @param changes arquivos pendentes dentro da pasta do projeto
 * @param files os primeiros pendentes, por tipo
 * @param upstream branch remota acompanhada, ou nulo
 * @param ahead commits ainda não enviados, conforme o último fetch
 * @param behind commits remotos ainda não trazidos, conforme o último fetch
 * @param message por que não foi consultado, quando {@code state} não é OK
 */
record GitStatus(
        State state,
        String branch,
        String commit,
        int changes,
        List<PendingFile> files,
        String upstream,
        int ahead,
        int behind,
        Instant lastFetch,
        String message) {

    enum State {
        OK,
        NOT_REPOSITORY,
        /** O Git não está instalado. */
        UNAVAILABLE,
        /** Consultar poderia executar algo ou sair da pasta autorizada. */
        REFUSED,
        FAILED
    }

    enum Kind {
        ADDED,
        MODIFIED,
        DELETED,
        UNTRACKED,
        CONFLICT
    }

    /**
     * @param staged já preparado para o próximo commit
     */
    record PendingFile(Kind kind, String path, boolean staged) {}

    static GitStatus without(State state, String message) {
        return new GitStatus(state, null, null, 0, List.of(), null, 0, 0, null, message);
    }
}
