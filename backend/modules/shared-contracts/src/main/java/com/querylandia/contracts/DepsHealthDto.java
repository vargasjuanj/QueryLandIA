package com.querylandia.contracts;

public record DepsHealthDto(
        boolean postgresAvailable, String postgresMessage, boolean ollamaAvailable, String ollamaModel) {}
