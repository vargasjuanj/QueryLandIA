package com.querylandia.contracts;

import jakarta.validation.constraints.NotBlank;

public record MaintainTableRequest(
        @NotBlank(message = "La tabla es obligatoria") String table,

        @NotBlank(message = "La acción CBO (ANALYZE o CLUSTER) es obligatoria")
        String action,

        String indexName) {}
