package com.querylandia.contracts;

import org.jspecify.annotations.Nullable;

public record DiagnosticFindingDto(
        String ruleCode,
        String severity,
        String title,
        String evidence,
        String explanation,
        String suggestedAction,
        @Nullable CreateIndexRequest suggestedIndex,
        @Nullable String suggestedSql) {}
