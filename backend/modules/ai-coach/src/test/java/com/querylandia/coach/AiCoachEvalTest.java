package com.querylandia.coach;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.coach.application.port.out.TuningKnowledgePort;
import com.querylandia.coach.application.usecase.AskAiCoachUseCase;
import com.querylandia.coach.domain.service.AiCoachPromptBuilder;
import com.querylandia.coach.domain.service.AiSuggestionValidator;
import com.querylandia.coach.infrastructure.config.OllamaProperties;
import com.querylandia.coach.infrastructure.knowledge.LocalMarkdownKnowledgeAdapter;
import com.querylandia.coach.infrastructure.ollama.OllamaLocalAiAdapter;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.ColumnSchemaDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.IndexMethod;
import com.querylandia.contracts.TableSchemaDto;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("eval")
class AiCoachEvalTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void evaluatesAllFifteenGoldenCasesAgainstKnowledgeAndSchemaGuardrails() throws Exception {
        Path casesPath = resolveEvalsPath();
        assertThat(casesPath).exists();

        JsonNode cases = objectMapper.readTree(Files.readString(casesPath));
        assertThat(cases.size()).isEqualTo(15);

        TuningKnowledgePort knowledgePort = new LocalMarkdownKnowledgeAdapter();
        LlmClientPort llmPort = selectLlmPort();
        AskAiCoachUseCase useCase =
                new AskAiCoachUseCase(knowledgePort, llmPort, new AiCoachPromptBuilder(), new AiSuggestionValidator());

        List<TableSchemaDto> schema = sandboxSchema();

        for (JsonNode c : cases) {
            String sql = c.path("sql").asString("");
            String expectedRule = c.path("expectedRule").asString("");
            boolean expectSuggestedIndex = c.path("expectSuggestedIndex").asBoolean(false);
            String expectedTable = c.path("expectedIndexTable").asString("");
            String expectedLeadCol = c.path("expectedLeadColumn").asString("");
            String userQuestion = c.path("userQuestion").isMissingNode()
                    ? null
                    : c.path("userQuestion").asString(null);

            ExplainSummaryDto summary = new ExplainSummaryDto(
                    0.2,
                    10.0,
                    c.path("totalSharedBlocks").asLong(0),
                    0,
                    c.path("totalSharedBlocks").asLong(0),
                    c.path("rowsRemovedByFilter").asLong(0),
                    0,
                    c.path("rootNodeType").asString("Seq Scan"),
                    c.path("hasSeqScan").asBoolean(false),
                    c.path("hasSort").asBoolean(false),
                    "Index Only Scan".equals(c.path("rootNodeType").asString("")));

            List<DiagnosticFindingDto> findings = new ArrayList<>();
            if (!expectedRule.isBlank()) {
                CreateIndexRequest idx = expectSuggestedIndex
                        ? new CreateIndexRequest(
                                expectedTable,
                                List.of(expectedLeadCol),
                                "PG-R04".equals(expectedRule) ? List.of("total_amount") : List.of(),
                                null,
                                null,
                                IndexMethod.BTREE)
                        : null;
                findings.add(new DiagnosticFindingDto(
                        expectedRule,
                        "HIGH",
                        "Evaluación " + expectedRule,
                        "Bloques=" + summary.totalSharedBlocks(),
                        "Regla " + expectedRule,
                        "Aplicar optimización " + expectedRule,
                        idx,
                        c.path("expectSuggestedSql").asBoolean(false) ? "-- rewrite" : null));
            }

            AiCoachResponseDto result = useCase.ask(new AiCoachRequest(sql, summary, findings, schema, userQuestion));

            assertThat(result.diagnosis()).isNotBlank();
            assertThat(result.whyItHappened()).isNotBlank();
            assertThat(result.recommendation()).isNotBlank();
            if (!expectedRule.isBlank()) {
                assertThat(result.citedRules()).contains(expectedRule);
            }
            if (result.suggestedIndex() != null) {
                assertThat(result.suggestedIndex().table()).isIn("orders", "customers");
            }
            if (expectSuggestedIndex && !expectedLeadCol.isBlank()) {
                assertThat(result.suggestedIndex()).isNotNull();
                assertThat(result.suggestedIndex().keyColumns()).contains(expectedLeadCol);
            }
        }
    }

    private LlmClientPort selectLlmPort() {
        if (Boolean.getBoolean("querylandia.eval.live")) {
            OllamaProperties props = new OllamaProperties("http://localhost:11434", "qwen2.5-coder:3b", 90);
            SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
            f.setConnectTimeout(Duration.ofSeconds(5));
            f.setReadTimeout(Duration.ofSeconds(90));
            RestClient client = RestClient.builder()
                    .baseUrl(props.baseUrl())
                    .requestFactory(f)
                    .build();
            return new OllamaLocalAiAdapter(client, client, props, objectMapper);
        }
        return new LlmClientPort() {
            @Override
            public Optional<AiCoachResponseDto> generateCoaching(String systemPrompt, String userPrompt, String model) {
                return Optional.empty();
            }

            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public String configuredModel() {
                return "eval-deterministic";
            }
        };
    }

    private static Path resolveEvalsPath() {
        Path direct = Path.of("evals", "cases.json");
        if (Files.exists(direct)) {
            return direct;
        }
        Path fromBackend = Path.of("..", "..", "..", "evals", "cases.json");
        if (Files.exists(fromBackend)) {
            return fromBackend;
        }
        return Path.of("d:/Documents/Proyectos/QueryLandIA/evals/cases.json");
    }

    private static List<TableSchemaDto> sandboxSchema() {
        return List.of(
                new TableSchemaDto(
                        "ql_sandbox",
                        "orders",
                        50_000,
                        640,
                        List.of(
                                new ColumnSchemaDto("id", "bigint", false),
                                new ColumnSchemaDto("customer_id", "integer", false),
                                new ColumnSchemaDto("status", "varchar", false),
                                new ColumnSchemaDto("region", "varchar", false),
                                new ColumnSchemaDto("created_at", "timestamp", false),
                                new ColumnSchemaDto("total_amount", "numeric", false),
                                new ColumnSchemaDto("notes", "text", false)),
                        List.of()),
                new TableSchemaDto(
                        "ql_sandbox",
                        "customers",
                        2_000,
                        15,
                        List.of(
                                new ColumnSchemaDto("id", "integer", false),
                                new ColumnSchemaDto("full_name", "varchar", false),
                                new ColumnSchemaDto("tier", "varchar", false),
                                new ColumnSchemaDto("created_at", "timestamp", false)),
                        List.of()));
    }
}
