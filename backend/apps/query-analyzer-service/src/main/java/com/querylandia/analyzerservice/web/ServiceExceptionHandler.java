package com.querylandia.analyzerservice.web;

import com.querylandia.analyzer.domain.exception.InvalidSqlSafetyException;
import com.querylandia.analyzer.domain.exception.QueryLandiaDomainException;
import com.querylandia.analyzer.domain.exception.SandboxDdlException;
import com.querylandia.analyzer.domain.exception.SqlExecutionException;
import com.querylandia.contracts.ApiErrorCodes;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ServiceExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ServiceExceptionHandler.class);

    @ExceptionHandler(InvalidSqlSafetyException.class)
    public ProblemDetail handleInvalidSql(InvalidSqlSafetyException ex) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                ApiErrorCodes.UNSUPPORTED_SQL.name(),
                "Consulta SQL no permitida",
                ex.getMessage());
    }

    @ExceptionHandler(SandboxDdlException.class)
    public ProblemDetail handleSandboxDdl(SandboxDdlException ex) {
        return buildProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                ApiErrorCodes.SANDBOX_DDL_ERROR.name(),
                "Operación de índice no permitida",
                ex.getMessage());
    }

    @ExceptionHandler(SqlExecutionException.class)
    public ProblemDetail handleSqlExecution(SqlExecutionException ex) {
        return buildProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                ApiErrorCodes.SQL_EXECUTION_ERROR.name(),
                "Error ejecutando consulta en PostgreSQL",
                ex.getMessage());
    }

    @ExceptionHandler(QueryLandiaDomainException.class)
    public ProblemDetail handleDomain(QueryLandiaDomainException ex) {
        return buildProblem(HttpStatus.BAD_REQUEST, ex.errorCode(), "Error de dominio", ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult()
                .getFieldErrors()
                .forEach(err -> fieldErrors.putIfAbsent(err.getField(), err.getDefaultMessage()));
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        ProblemDetail problem = buildProblem(
                HttpStatus.BAD_REQUEST, ApiErrorCodes.VALIDATION_ERROR.name(), "Validación fallida", details);
        problem.setProperty("errors", fieldErrors);
        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Error inesperado en query-analyzer-service", ex);
        return buildProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                ApiErrorCodes.INTERNAL_ERROR.name(),
                "Error interno",
                "Se produjo un error inesperado procesando la solicitud.");
    }

    private ProblemDetail buildProblem(HttpStatus status, String errorCode, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("errorCode", errorCode);
        problem.setProperty("timestamp", Instant.now().toString());
        return problem;
    }
}
