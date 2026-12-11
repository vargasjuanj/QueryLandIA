package com.querylandia.contracts;

import java.util.List;

public record TableSchemaDto(
        String schemaName,
        String tableName,
        long estimatedRows,
        long heapPages,
        List<ColumnSchemaDto> columns,
        List<IndexInfoDto> indexes,
        long tableSizeBytes) {

    public TableSchemaDto(
            String schemaName,
            String tableName,
            long estimatedRows,
            long heapPages,
            List<ColumnSchemaDto> columns,
            List<IndexInfoDto> indexes) {
        this(schemaName, tableName, estimatedRows, heapPages, columns, indexes, 0L);
    }
}
