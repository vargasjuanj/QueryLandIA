package com.querylandia.contracts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record CreateIndexRequest(
        @NotBlank @Pattern(regexp = "^[a-z_][a-z0-9_]*$") String table,
        @NotEmpty @Size(max = 4) List<String> keyColumns,
        @Nullable @Size(max = 6) List<String> includeColumns,
        @Nullable String partialColumn,
        @Nullable String partialValue,
        @Nullable IndexMethod method) {}
