package com.querylandia.contracts;

public record PlanComparisonDto(
        long sharedBlocksDelta,
        double sharedBlocksReductionPct,
        long rowsRemovedDelta,
        double executionTimeDeltaMs,
        long heapFetchesDelta,
        String operatorTransition,
        String verdict,
        String explanation) {}
