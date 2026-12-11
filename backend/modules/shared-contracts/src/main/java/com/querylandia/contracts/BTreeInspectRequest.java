package com.querylandia.contracts;

import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

public record BTreeInspectRequest(
        @NotBlank(message = "La consulta SQL es obligatoria") String sql,

        @Nullable String tableName,
        @Nullable String preferredIndexName) {}
