package com.querylandia.analyzer.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "querylandia.postgres")
public record PostgresProperties(
        boolean enabled,
        String host,
        int port,
        String database,
        String ownerUser,
        String ownerPassword,
        String roUser,
        String roPassword,
        String sandboxUser,
        String sandboxPassword) {

    public String jdbcUrl() {
        return "jdbc:postgresql://" + host + ":" + port + "/" + database;
    }
}
