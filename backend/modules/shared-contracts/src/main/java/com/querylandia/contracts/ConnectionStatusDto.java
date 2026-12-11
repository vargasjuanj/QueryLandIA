package com.querylandia.contracts;

public record ConnectionStatusDto(
        boolean external, String host, int port, String database, String schema, int tableCount, String message) {}
