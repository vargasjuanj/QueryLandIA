package com.querylandia.analyzer.infrastructure.config;

import com.querylandia.analyzer.application.port.out.DatabaseExplainPort;
import com.querylandia.analyzer.application.port.out.ExternalConnectionPort;
import com.querylandia.analyzer.application.port.out.IndexMetadataPort;
import com.querylandia.analyzer.application.port.out.SandboxDdlPort;
import com.querylandia.analyzer.application.port.out.SchemaMetadataPort;
import com.querylandia.analyzer.application.usecase.AnalyzeQueryUseCase;
import com.querylandia.analyzer.application.usecase.ComparePlansUseCase;
import com.querylandia.analyzer.application.usecase.GetSchemaAndChallengesUseCase;
import com.querylandia.analyzer.application.usecase.InspectBTreeUseCase;
import com.querylandia.analyzer.application.usecase.ManageConnectionUseCase;
import com.querylandia.analyzer.application.usecase.ManageSandboxIndexUseCase;
import com.querylandia.analyzer.domain.rule.DiagnosticRuleEngine;
import com.querylandia.analyzer.domain.service.BTreeSampleBuilder;
import com.querylandia.analyzer.domain.service.PlanDiffEngine;
import com.querylandia.analyzer.domain.service.SqlSafetyValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class QueryAnalyzerBeanConfig {

    @Bean
    public SqlSafetyValidator sqlSafetyValidator() {
        return new SqlSafetyValidator();
    }

    @Bean
    public DiagnosticRuleEngine diagnosticRuleEngine() {
        return DiagnosticRuleEngine.defaultEngine();
    }

    @Bean
    public PlanDiffEngine planDiffEngine() {
        return new PlanDiffEngine();
    }

    @Bean
    public BTreeSampleBuilder bTreeSampleBuilder() {
        return new BTreeSampleBuilder();
    }

    @Bean
    public AnalyzeQueryUseCase analyzeQueryUseCase(
            SqlSafetyValidator sqlSafetyValidator,
            DatabaseExplainPort databaseExplainPort,
            SchemaMetadataPort schemaMetadataPort,
            DiagnosticRuleEngine diagnosticRuleEngine) {
        return new AnalyzeQueryUseCase(
                sqlSafetyValidator, databaseExplainPort, schemaMetadataPort, diagnosticRuleEngine);
    }

    @Bean
    public ComparePlansUseCase comparePlansUseCase(
            AnalyzeQueryUseCase analyzeQueryUseCase, PlanDiffEngine planDiffEngine) {
        return new ComparePlansUseCase(analyzeQueryUseCase, planDiffEngine);
    }

    @Bean
    public InspectBTreeUseCase inspectBTreeUseCase(
            AnalyzeQueryUseCase analyzeQueryUseCase,
            IndexMetadataPort indexMetadataPort,
            BTreeSampleBuilder bTreeSampleBuilder) {
        return new InspectBTreeUseCase(analyzeQueryUseCase, indexMetadataPort, bTreeSampleBuilder);
    }

    @Bean
    public ManageSandboxIndexUseCase manageSandboxIndexUseCase(SandboxDdlPort sandboxDdlPort) {
        return new ManageSandboxIndexUseCase(sandboxDdlPort);
    }

    @Bean
    public GetSchemaAndChallengesUseCase getSchemaAndChallengesUseCase(SchemaMetadataPort schemaMetadataPort) {
        return new GetSchemaAndChallengesUseCase(schemaMetadataPort);
    }

    @Bean
    public ManageConnectionUseCase manageConnectionUseCase(ExternalConnectionPort externalConnectionPort) {
        return new ManageConnectionUseCase(externalConnectionPort);
    }
}
