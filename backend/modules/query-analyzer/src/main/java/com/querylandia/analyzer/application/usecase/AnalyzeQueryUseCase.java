package com.querylandia.analyzer.application.usecase;

import com.querylandia.analyzer.application.port.out.DatabaseExplainPort;
import com.querylandia.analyzer.application.port.out.SchemaMetadataPort;
import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.rule.DiagnosticRuleEngine;
import com.querylandia.analyzer.domain.rule.RuleEvaluationContext;
import com.querylandia.analyzer.domain.service.SqlSafetyValidator;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.TableSchemaDto;
import java.util.List;

public class AnalyzeQueryUseCase {

    private final SqlSafetyValidator sqlSafetyValidator;
    private final DatabaseExplainPort databaseExplainPort;
    private final SchemaMetadataPort schemaMetadataPort;
    private final DiagnosticRuleEngine diagnosticRuleEngine;

    public AnalyzeQueryUseCase(
            SqlSafetyValidator sqlSafetyValidator,
            DatabaseExplainPort databaseExplainPort,
            SchemaMetadataPort schemaMetadataPort,
            DiagnosticRuleEngine diagnosticRuleEngine) {
        this.sqlSafetyValidator = sqlSafetyValidator;
        this.databaseExplainPort = databaseExplainPort;
        this.schemaMetadataPort = schemaMetadataPort;
        this.diagnosticRuleEngine = diagnosticRuleEngine;
    }

    public ExplainAnalysis analyze(String rawSql) {
        List<TableSchemaDto> schema = loadSchemaSafely();
        java.util.Set<String> allowedTables = new java.util.HashSet<>();
        for (TableSchemaDto tbl : schema) {
            if (tbl.tableName() != null && !tbl.tableName().isBlank()) {
                String name = tbl.tableName().toLowerCase(java.util.Locale.ROOT).trim();
                allowedTables.add(name);
                if (tbl.schemaName() != null && !tbl.schemaName().isBlank()) {
                    allowedTables.add(
                            tbl.schemaName().toLowerCase(java.util.Locale.ROOT).trim() + "." + name);
                }
            }
        }
        String safeSql = allowedTables.isEmpty()
                ? sqlSafetyValidator.validateAndNormalizeSelect(rawSql)
                : sqlSafetyValidator.validateAndNormalizeSelect(rawSql, allowedTables);
        ExplainAnalysis raw = databaseExplainPort.executeExplainAndSample(safeSql);
        List<DiagnosticFindingDto> findings =
                diagnosticRuleEngine.analyzeAll(new RuleEvaluationContext(safeSql, raw, schema));
        return new ExplainAnalysis(raw.sql(), raw.summary(), raw.planTree(), raw.rawPlanJson(), raw.grid(), findings);
    }

    private List<TableSchemaDto> loadSchemaSafely() {
        try {
            List<TableSchemaDto> schema = schemaMetadataPort.loadSandboxSchema();
            return schema == null ? List.of() : schema;
        } catch (Exception ignored) {
            return List.of();
        }
    }
}
