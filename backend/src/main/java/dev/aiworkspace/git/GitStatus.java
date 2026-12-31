package dev.aiworkspace.git;

/**
 * @param branch nulo quando o repositório está em um commit sem branch
 * @param commit nulo quando ainda não há commits
 * @param changes arquivos pendentes dentro da pasta do projeto
 * @param message por que não foi consultado, quando {@code state} não é OK
 */
record GitStatus(State state, String branch, String commit, int changes, String message) {

    enum State {
        OK,
        NOT_REPOSITORY,
        /** O Git não está instalado. */
        UNAVAILABLE,
        /** Consultar poderia executar algo ou sair da pasta autorizada. */
        REFUSED,
        FAILED
    }

    static GitStatus without(State state, String message) {
        return new GitStatus(state, null, null, 0, message);
    }
}
