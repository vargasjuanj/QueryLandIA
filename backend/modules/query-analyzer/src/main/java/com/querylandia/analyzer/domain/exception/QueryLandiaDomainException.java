package com.querylandia.analyzer.domain.exception;

public abstract class QueryLandiaDomainException extends RuntimeException {

    private final String errorCode;

    protected QueryLandiaDomainException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    protected QueryLandiaDomainException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
