package com.querylandia.contracts;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CompareRequest(
        @NotNull(message = "Baseline summary is required") @Valid ExplainSummaryDto baseline,

        @NotBlank(message = "Candidate SQL must not be blank") @Size(max = 32768) String candidateSql) {}
