package com.querylandia.analyzer.domain.model;

public record ExplainSummary(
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
