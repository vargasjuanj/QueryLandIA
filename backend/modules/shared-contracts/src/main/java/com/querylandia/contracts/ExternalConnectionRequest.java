package com.querylandia.contracts;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExternalConnectionRequest(
        @NotBlank @Size(max = 255) String host,
        @Min(1) @Max(65535) int port,
        @NotBlank @Size(max = 128) String database,
        @NotBlank @Size(max = 128) String schema,
        @NotBlank @Size(max = 128) String username,
        @Size(max = 256) String password,
        boolean ssl) {}
