package com.querylandia.analyzer.domain.exception;

public final class SandboxDdlException extends QueryLandiaDomainException {

    public SandboxDdlException(String message) {
        super("SANDBOX_DDL_ERROR", message);
    }

    public SandboxDdlException(String message, Throwable cause) {
        super("SANDBOX_DDL_ERROR", message, cause);
    }
}
