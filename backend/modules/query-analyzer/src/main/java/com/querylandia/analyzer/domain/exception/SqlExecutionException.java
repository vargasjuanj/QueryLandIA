package com.querylandia.analyzer.domain.exception;

public final class SqlExecutionException extends QueryLandiaDomainException {

    public SqlExecutionException(String message, Throwable cause) {
        super("SQL_EXECUTION_ERROR", message, cause);
    }

    public SqlExecutionException(String message) {
        super("SQL_EXECUTION_ERROR", message);
    }
}
