package com.querylandia.contracts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AiCoachRequest(
        @NotBlank(message = "La consulta SQL es obligatoria") String sql,

        @NotNull ExplainSummaryDto summary,
        @NotNull List<DiagnosticFindingDto> diagnostics,
        @NotNull List<TableSchemaDto> schema,
        @Nullable String userQuestion) {

    public AiCoachRequest {
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
        schema = schema == null ? List.of() : List.copyOf(schema);
    }
}
