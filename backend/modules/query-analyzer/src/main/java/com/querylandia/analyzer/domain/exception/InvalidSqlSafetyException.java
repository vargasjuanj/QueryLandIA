package com.querylandia.analyzer.domain.exception;

public final class InvalidSqlSafetyException extends QueryLandiaDomainException {

    public InvalidSqlSafetyException(String message) {
        super("UNSUPPORTED_SQL", message);
    }

    public InvalidSqlSafetyException(String message, Throwable cause) {
        super("UNSUPPORTED_SQL", message, cause);
    }
}
