package com.querylandia.contracts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExplainRequest(
        @NotBlank(message = "SQL query must not be blank") @Size(max = 32768, message = "SQL query must not exceed 32768 characters") String sql) {}
