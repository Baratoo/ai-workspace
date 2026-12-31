package dev.aiworkspace.shared;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Erro esperado, com mensagem segura para exibir e código estável para a interface. */
public final class ApiException extends ErrorResponseException {

    public ApiException(HttpStatus status, String code, String detail) {
        super(status, problem(status, code, detail), null);
    }

    public static ApiException accessDenied() {
        return new ApiException(
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "O caminho está fora da pasta autorizada ou não pode ser lido.");
    }

    public static ApiException invalidDirectory(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DIRECTORY", detail);
    }

    public static ApiException notFound() {
        return notFound("Pasta não encontrada. Ela pode ter sido movida.");
    }

    public static ApiException notFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", detail);
    }

    public static ApiException conflict(String code, String detail) {
        return new ApiException(HttpStatus.CONFLICT, code, detail);
    }

    public static ApiException rejected(String code, String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, code, detail);
    }

    public String code() {
        return String.valueOf(getBody().getProperties().get("code"));
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
