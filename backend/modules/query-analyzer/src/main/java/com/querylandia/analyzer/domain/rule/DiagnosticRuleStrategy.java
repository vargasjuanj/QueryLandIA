package com.querylandia.analyzer.domain.rule;

import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.List;

public interface DiagnosticRuleStrategy {

    List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context);
}
