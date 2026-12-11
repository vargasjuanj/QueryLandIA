package com.querylandia.analyzer.domain.model;

import java.util.List;

public record IndexStatsSnapshot(
        String tableName,
        String indexName,
        List<String> keyColumns,
        List<String> includedColumns,
        String partialPredicate,
        long heapPages,
        long estimatedRows,
        double correlation,
        double nDistinct,
        List<String> sampleValues,
        List<String> availableIndexes,
        PhysicalBTreeSnapshot physicalSnapshot) {

    public IndexStatsSnapshot(
            String tableName,
            String indexName,
            List<String> keyColumns,
            List<String> includedColumns,
            String partialPredicate,
            long heapPages,
            long estimatedRows,
            double correlation,
            double nDistinct,
            List<String> sampleValues,
            List<String> availableIndexes) {
        this(
                tableName,
                indexName,
                keyColumns,
                includedColumns,
                partialPredicate,
                heapPages,
                estimatedRows,
                correlation,
                nDistinct,
                sampleValues,
                availableIndexes,
                null);
    }

    public IndexStatsSnapshot {
        keyColumns = keyColumns == null ? List.of() : List.copyOf(keyColumns);
        includedColumns = includedColumns == null ? List.of() : List.copyOf(includedColumns);
        sampleValues = sampleValues == null ? List.of() : List.copyOf(sampleValues);
        availableIndexes = availableIndexes == null ? List.of() : List.copyOf(availableIndexes);
    }

    public boolean hasIndex() {
        return indexName != null && !indexName.isBlank();
    }
}
