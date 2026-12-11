package com.querylandia.contracts;

/** Typed error codes returned inside RFC 7807 ProblemDetail payloads. */
public enum ApiErrorCodes {
    VALIDATION_ERROR,
    UNSUPPORTED_SQL,
    SQL_EXECUTION_ERROR,
    SANDBOX_DDL_ERROR,
    RESOURCE_NOT_FOUND,
    DEPENDENCY_UNAVAILABLE,
    INTERNAL_ERROR
}
