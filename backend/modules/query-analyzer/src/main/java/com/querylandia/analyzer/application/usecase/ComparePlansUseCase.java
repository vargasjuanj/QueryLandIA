package com.querylandia.analyzer.application.usecase;

import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.service.PlanDiffEngine;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.PlanComparisonDto;

public class ComparePlansUseCase {

    private final AnalyzeQueryUseCase analyzeQueryUseCase;
    private final PlanDiffEngine planDiffEngine;

    public ComparePlansUseCase(AnalyzeQueryUseCase analyzeQueryUseCase, PlanDiffEngine planDiffEngine) {
        this.analyzeQueryUseCase = analyzeQueryUseCase;
        this.planDiffEngine = planDiffEngine;
    }

    public ComparisonResult compare(ExplainSummaryDto baseline, String candidateSql) {
        ExplainAnalysis candidate = analyzeQueryUseCase.analyze(candidateSql);
        PlanComparisonDto comparison = planDiffEngine.compare(baseline, candidate.summary());
        return new ComparisonResult(candidate, comparison);
    }

    public record ComparisonResult(ExplainAnalysis candidateAnalysis, PlanComparisonDto comparison) {}
}
