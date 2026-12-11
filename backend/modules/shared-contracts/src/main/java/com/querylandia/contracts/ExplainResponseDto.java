package com.querylandia.contracts;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record ExplainResponseDto(
        String sql,
        ExplainSummaryDto summary,
        ExplainPlanNodeDto planTree,
        String rawPlanJson,
        QueryResultGridDto grid,
        List<DiagnosticFindingDto> diagnostics,
        @Nullable BTreeVisualizationDto btreeVisualization) {}
