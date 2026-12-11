package com.querylandia.contracts;

public record ExplainSummaryDto(
        double planningTimeMs,
        double executionTimeMs,
        long totalSharedHitBlocks,
        long totalSharedReadBlocks,
        long totalSharedBlocks,
        long totalRowsRemovedByFilter,
        long totalHeapFetches,
        String rootNodeType,
        boolean hasSeqScan,
        boolean hasSort,
        boolean hasIndexOnlyScan) {}
