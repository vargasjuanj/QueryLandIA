package com.querylandia.contracts;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record BTreeVisualizationDto(
        String tableName,
        @Nullable String indexName,
        List<String> keyColumns,
        List<String> includedColumns,
        @Nullable String partialPredicate,
        String accessMode,
        String reason,
        long heapPages,
        long estimatedRows,
        int treeHeight,
        double correlation,
        double nDistinct,
        List<BTreeNodeDto> nodes,
        List<BTreeEdgeDto> edges,
        List<String> availableIndexes,
        String inspectionSource,
        @Nullable Integer rootBlock,
        @Nullable Integer totalIndexPages) {

    public BTreeVisualizationDto {
        inspectionSource = (inspectionSource == null || inspectionSource.isBlank()) ? "PG_STATS" : inspectionSource;
    }

    public BTreeVisualizationDto(
            String tableName,
            @Nullable String indexName,
            List<String> keyColumns,
            List<String> includedColumns,
            @Nullable String partialPredicate,
            String accessMode,
            String reason,
            long heapPages,
            long estimatedRows,
            int treeHeight,
            double correlation,
            double nDistinct,
            List<BTreeNodeDto> nodes,
            List<BTreeEdgeDto> edges,
            List<String> availableIndexes) {
        this(
                tableName,
                indexName,
                keyColumns,
                includedColumns,
                partialPredicate,
                accessMode,
                reason,
                heapPages,
                estimatedRows,
                treeHeight,
                correlation,
                nDistinct,
                nodes,
                edges,
                availableIndexes,
                "PG_STATS",
                null,
                null);
    }
}
