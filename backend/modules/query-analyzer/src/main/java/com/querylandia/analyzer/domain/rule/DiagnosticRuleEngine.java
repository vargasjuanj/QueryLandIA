package com.querylandia.analyzer.domain.rule;

import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class DiagnosticRuleEngine {

    private final List<DiagnosticRuleStrategy> strategies;

    public DiagnosticRuleEngine(List<DiagnosticRuleStrategy> strategies) {
        this.strategies = List.copyOf(strategies);
    }

    public static DiagnosticRuleEngine defaultEngine() {
        return new DiagnosticRuleEngine(List.of(
                new NonSargablePredicateRule(),
                new SeqScanLargeTableRule(),
                new FilterAfterIndexRule(),
                new HeapFetchCoveringRule(),
                new HighSortCostRule(),
                new PaginationAndAntiJoinRule(),
                new BadRowEstimateRule(),
                new OverIndexingDmlRule()));
    }

    public List<DiagnosticFindingDto> analyzeAll(RuleEvaluationContext context) {
        Map<String, DiagnosticFindingDto> deduped = new LinkedHashMap<>();
        for (DiagnosticRuleStrategy strategy : strategies) {
            for (DiagnosticFindingDto f : strategy.evaluate(context)) {
                String key = f.ruleCode() + "|" + f.title();
                deduped.putIfAbsent(key, f);
            }
        }
        return deduped.values().stream()
                .sorted((a, b) -> Integer.compare(severityRank(a.severity()), severityRank(b.severity())))
                .limit(6)
                .toList();
    }

    private static int severityRank(String severity) {
        if ("HIGH".equalsIgnoreCase(severity)) return 0;
        if ("MEDIUM".equalsIgnoreCase(severity)) return 1;
        return 2;
    }
}
