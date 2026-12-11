package com.querylandia.contracts;

public record IndexInfoDto(
        String indexName, String tableName, String definition, boolean experimentIndex, long sizeBytes) {

    public IndexInfoDto(String indexName, String tableName, String definition, boolean experimentIndex) {
        this(indexName, tableName, definition, experimentIndex, 0L);
    }
}
