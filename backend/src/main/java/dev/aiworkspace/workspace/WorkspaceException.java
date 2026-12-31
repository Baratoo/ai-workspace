package dev.aiworkspace.workspace;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Erro esperado, com mensagem segura para exibir e código estável para a interface. */
class WorkspaceException extends ErrorResponseException {

    private WorkspaceException(HttpStatus status, String code, String detail) {
        super(status, problem(status, code, detail), null);
    }

    static WorkspaceException accessDenied() {
        return new WorkspaceException(
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "O caminho está fora da pasta autorizada ou não pode ser lido.");
    }

    static WorkspaceException invalidDirectory(String detail) {
        return new WorkspaceException(HttpStatus.BAD_REQUEST, "INVALID_DIRECTORY", detail);
    }

    static WorkspaceException notFound() {
        return new WorkspaceException(
                HttpStatus.NOT_FOUND,
                "NOT_FOUND",
                "Pasta não encontrada. Ela pode ter sido movida.");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
