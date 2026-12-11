package com.querylandia.analyzer.domain.model;

import java.util.List;

public record ExplainNode(
        String id,
        String nodeType,
        String relationName,
        String indexName,
        String alias,
        double startupCost,
        double totalCost,
        long planRows,
        long actualRows,
        long actualLoops,
        double actualTotalTimeMs,
        double exclusiveTimeMs,
        long sharedHitBlocks,
        long sharedReadBlocks,
        long exclusiveSharedBlocks,
        long heapFetches,
        long rowsRemovedByFilter,
        String indexCond,
        String filter,
        String joinFilter,
        List<String> sortKey,
        String sortSpaceType,
        List<String> badges,
        List<ExplainNode> children) {

    public long totalBlocks() {
        return sharedHitBlocks + sharedReadBlocks;
    }
}
