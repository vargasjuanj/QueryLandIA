package com.querylandia.contracts;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record ExplainPlanNodeDto(
        String id,
        String nodeType,
        @Nullable String relationName,
        @Nullable String indexName,
        @Nullable String alias,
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
        @Nullable String indexCond,
        @Nullable String filter,
        @Nullable String joinFilter,
        @Nullable List<String> sortKey,
        @Nullable String sortSpaceType,
        List<String> badges,
        List<ExplainPlanNodeDto> children) {}
