package com.querylandia.analyzer.domain.model;

import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.List;

public record ExplainAnalysis(
        String sql,
        ExplainSummary summary,
        ExplainNode planTree,
        String rawPlanJson,
        QueryGrid grid,
        List<DiagnosticFindingDto> diagnostics) {}
