package com.querylandia.contracts;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AiCoachResponseDto(
        boolean degradedMode,
        String model,
        String diagnosis,
        String whyItHappened,
        String recommendation,
        @Nullable CreateIndexRequest suggestedIndex,
        @Nullable String suggestedSql,
        List<String> citedRules) {

    public AiCoachResponseDto {
        citedRules = citedRules == null ? List.of() : List.copyOf(citedRules);
    }
}
