package com.querylandia.analyzer.domain.service;

import com.querylandia.analyzer.domain.model.ExplainSummary;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.PlanComparisonDto;

public class PlanDiffEngine {

    public PlanComparisonDto compare(ExplainSummaryDto baseline, ExplainSummary candidate) {
        long blocksDelta = candidate.totalSharedBlocks() - baseline.totalSharedBlocks();
        double reductionPct = baseline.totalSharedBlocks() > 0
                ? round1(((baseline.totalSharedBlocks() - candidate.totalSharedBlocks()) * 100.0)
                        / baseline.totalSharedBlocks())
                : 0.0;
        long rowsRemovedDelta = candidate.totalRowsRemovedByFilter() - baseline.totalRowsRemovedByFilter();
        double execTimeDelta = round2(candidate.executionTimeMs() - baseline.executionTimeMs());
        long heapFetchesDelta = candidate.totalHeapFetches() - baseline.totalHeapFetches();

        String transition = baseline.rootNodeType() + " -> " + candidate.rootNodeType();

        String verdict;
        String explanation;
        if (blocksDelta < 0 || (blocksDelta == 0 && rowsRemovedDelta < 0)) {
            verdict = "IMPROVED";
            explanation = String.format(
                    java.util.Locale.ROOT,
                    "Reducción empírica de I/O: %d -> %d bloques (%.1f%% menos lecturas).",
                    baseline.totalSharedBlocks(),
                    candidate.totalSharedBlocks(),
                    reductionPct);
        } else if (blocksDelta > 0) {
            verdict = "REGRESSION";
            explanation = "Regresión detectada: el nuevo plan leyó "
                    + blocksDelta
                    + " bloques adicionales respecto al baseline.";
        } else {
            verdict = "NEUTRAL";
            explanation =
                    "Sin cambios significativos en bloques leídos (" + candidate.totalSharedBlocks() + " bloques).";
        }

        return new PlanComparisonDto(
                blocksDelta,
                reductionPct,
                rowsRemovedDelta,
                execTimeDelta,
                heapFetchesDelta,
                transition,
                verdict,
                explanation);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
