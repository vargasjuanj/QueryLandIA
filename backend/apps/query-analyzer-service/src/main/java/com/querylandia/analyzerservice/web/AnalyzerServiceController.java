package com.querylandia.analyzerservice.web;

import com.querylandia.analyzer.application.usecase.AnalyzeQueryUseCase;
import com.querylandia.analyzer.application.usecase.ComparePlansUseCase;
import com.querylandia.analyzer.application.usecase.GetSchemaAndChallengesUseCase;
import com.querylandia.analyzer.application.usecase.InspectBTreeUseCase;
import com.querylandia.analyzer.application.usecase.ManageConnectionUseCase;
import com.querylandia.analyzer.application.usecase.ManageSandboxIndexUseCase;
import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.infrastructure.persistence.QueryAnalyzerDtoMapper;
import com.querylandia.analyzerservice.client.RemoteAiCoachClient;
import com.querylandia.analyzerservice.events.AnalysisEventPublisher;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.BTreeInspectRequest;
import com.querylandia.contracts.BTreeVisualizationDto;
import com.querylandia.contracts.ChallengeDto;
import com.querylandia.contracts.CompareRequest;
import com.querylandia.contracts.CompareResponseDto;
import com.querylandia.contracts.ConnectionStatusDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.CreateIndexResponseDto;
import com.querylandia.contracts.DepsHealthDto;
import com.querylandia.contracts.ExplainRequest;
import com.querylandia.contracts.ExplainResponseDto;
import com.querylandia.contracts.ExternalConnectionRequest;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.MaintainTableRequest;
import com.querylandia.contracts.MaintainTableResponseDto;
import com.querylandia.contracts.TableSchemaDto;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AnalyzerServiceController {

    private final AnalyzeQueryUseCase analyzeQueryUseCase;
    private final ComparePlansUseCase comparePlansUseCase;
    private final InspectBTreeUseCase inspectBTreeUseCase;
    private final ManageSandboxIndexUseCase manageSandboxIndexUseCase;
    private final GetSchemaAndChallengesUseCase getSchemaAndChallengesUseCase;
    private final ManageConnectionUseCase manageConnectionUseCase;
    private final QueryAnalyzerDtoMapper mapper;
    private final RemoteAiCoachClient remoteAiCoachClient;
    private final AnalysisEventPublisher eventPublisher;

    public AnalyzerServiceController(
            AnalyzeQueryUseCase analyzeQueryUseCase,
            ComparePlansUseCase comparePlansUseCase,
            InspectBTreeUseCase inspectBTreeUseCase,
            ManageSandboxIndexUseCase manageSandboxIndexUseCase,
            GetSchemaAndChallengesUseCase getSchemaAndChallengesUseCase,
            ManageConnectionUseCase manageConnectionUseCase,
            QueryAnalyzerDtoMapper mapper,
            RemoteAiCoachClient remoteAiCoachClient,
            AnalysisEventPublisher eventPublisher) {
        this.analyzeQueryUseCase = analyzeQueryUseCase;
        this.comparePlansUseCase = comparePlansUseCase;
        this.inspectBTreeUseCase = inspectBTreeUseCase;
        this.manageSandboxIndexUseCase = manageSandboxIndexUseCase;
        this.getSchemaAndChallengesUseCase = getSchemaAndChallengesUseCase;
        this.manageConnectionUseCase = manageConnectionUseCase;
        this.mapper = mapper;
        this.remoteAiCoachClient = remoteAiCoachClient;
        this.eventPublisher = eventPublisher;
    }

    @PostMapping("/explain")
    public ExplainResponseDto explain(@Valid @RequestBody ExplainRequest request) {
        ExplainAnalysis analysis = analyzeQueryUseCase.analyze(request.sql());
        ExplainResponseDto dto = mapper.toResponseDto(analysis, inspectSafely(analysis));
        eventPublisher.publishExplainCompleted(dto);
        return dto;
    }

    @PostMapping("/compare")
    public CompareResponseDto compare(@Valid @RequestBody CompareRequest request) {
        var result = comparePlansUseCase.compare(request.baseline(), request.candidateSql());
        ExplainResponseDto candidateDto =
                mapper.toResponseDto(result.candidateAnalysis(), inspectSafely(result.candidateAnalysis()));
        eventPublisher.publishExplainCompleted(candidateDto);
        return new CompareResponseDto(candidateDto, result.comparison());
    }

    @PostMapping("/btree/inspect")
    public BTreeVisualizationDto inspectBTree(@Valid @RequestBody BTreeInspectRequest request) {
        return inspectBTreeUseCase.inspect(request.sql(), request.tableName(), request.preferredIndexName());
    }

    @PostMapping("/ai/coach")
    public AiCoachResponseDto aiCoach(@Valid @RequestBody AiCoachRequest request) {
        return remoteAiCoachClient.askCoach(request);
    }

    @GetMapping("/challenges")
    public List<ChallengeDto> challenges() {
        return getSchemaAndChallengesUseCase.getChallenges();
    }

    @GetMapping("/schema")
    public List<TableSchemaDto> schema() {
        return getSchemaAndChallengesUseCase.getSchema();
    }

    @GetMapping("/sandbox/indexes")
    public List<IndexInfoDto> listIndexes() {
        return manageSandboxIndexUseCase.listIndexes();
    }

    @PostMapping("/sandbox/indexes")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateIndexResponseDto createIndex(@Valid @RequestBody CreateIndexRequest request) {
        return manageSandboxIndexUseCase.createIndex(request);
    }

    @DeleteMapping("/sandbox/indexes/{indexName}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dropIndex(@PathVariable String indexName) {
        manageSandboxIndexUseCase.dropIndex(indexName);
    }

    @PostMapping("/sandbox/reset")
    public Map<String, Integer> resetIndexes() {
        return Map.of("droppedIndexes", manageSandboxIndexUseCase.resetExperimentIndexes());
    }

    @PostMapping("/sandbox/maintain")
    public MaintainTableResponseDto maintainTable(@Valid @RequestBody MaintainTableRequest request) {
        return manageSandboxIndexUseCase.maintainTable(request);
    }

    @GetMapping("/connection/status")
    public ConnectionStatusDto connectionStatus() {
        return manageConnectionUseCase.currentStatus();
    }

    @PostMapping("/connection/connect")
    public ConnectionStatusDto connectExternal(@Valid @RequestBody ExternalConnectionRequest request) {
        return manageConnectionUseCase.connect(request);
    }

    @PostMapping("/connection/disconnect")
    public ConnectionStatusDto disconnectExternal() {
        return manageConnectionUseCase.disconnect();
    }

    @GetMapping("/health/deps")
    public DepsHealthDto depsHealth() {
        boolean pgUp = getSchemaAndChallengesUseCase.isPostgresReachable();
        var aiHealth = remoteAiCoachClient.health();
        return new DepsHealthDto(
                pgUp,
                pgUp ? "PostgreSQL conectado (microservice mode)" : "PostgreSQL no disponible",
                aiHealth.serviceReachable() && aiHealth.ollamaAvailable(),
                aiHealth.model());
    }

    private BTreeVisualizationDto inspectSafely(ExplainAnalysis analysis) {
        try {
            return inspectBTreeUseCase.inspectFromAnalysis(analysis, null, null);
        } catch (Exception ignored) {
            return null;
        }
    }
}
