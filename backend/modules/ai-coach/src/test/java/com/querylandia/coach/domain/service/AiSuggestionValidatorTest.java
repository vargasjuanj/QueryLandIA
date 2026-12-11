package com.querylandia.coach.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.coach.domain.model.KnowledgeRule;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.ColumnSchemaDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.IndexMethod;
import com.querylandia.contracts.TableSchemaDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiSuggestionValidatorTest {

    private final AiSuggestionValidator validator = new AiSuggestionValidator();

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
                                new ColumnSchemaDto("total_amount", "numeric", false)),
                        List.of()),
                new TableSchemaDto(
                        "ql_sandbox",
                        "customers",
                        2_000,
                        15,
                        List.of(
                                new ColumnSchemaDto("id", "integer", false),
                                new ColumnSchemaDto("full_name", "varchar", false),
                                new ColumnSchemaDto("tier", "varchar", false)),
                        List.of()));
    }

    private static AiCoachRequest sampleRequest(List<DiagnosticFindingDto> findings) {
        return new AiCoachRequest(
                "SELECT created_at, total_amount FROM ql_sandbox.orders WHERE customer_id = 42",
                new ExplainSummaryDto(0.2, 12.0, 640, 0, 640, 49_970, 0, "Seq Scan", true, false, false),
                findings,
                sandboxSchema(),
                "¿Qué índice conviene crear?");
    }

    @Test
    @DisplayName("E1: Conserva columnas válidas de índice sugeridas por Ollama contra esquema activo")
    void preservesValidSuggestedIndexColumnsFromSchema() {
        CreateIndexRequest valid = new CreateIndexRequest(
                "ql_sandbox.orders",
                List.of("customer_id", "created_at DESC"),
                List.of("total_amount"),
                null,
                null,
                IndexMethod.BTREE);
        AiCoachResponseDto raw = new AiCoachResponseDto(
                false,
                "qwen2.5-coder:3b",
                "Seq Scan",
                "Sin índice",
                "Crear covering index",
                valid,
                null,
                List.of("PG-R04"));

        AiCoachResponseDto result = validator.validateAndSanitize(sampleRequest(List.of()), raw);
        assertThat(result.degradedMode()).isFalse();
        assertThat(result.suggestedIndex()).isNotNull();
        assertThat(result.suggestedIndex().table()).isEqualTo("orders");
        assertThat(result.suggestedIndex().keyColumns()).containsExactly("customer_id", "created_at");
        assertThat(result.suggestedIndex().includeColumns()).containsExactly("total_amount");
    }

    @Test
    @DisplayName("E2: Descarta tabla o columna inexistente (anti-alucinación LLM)")
    void stripsHallucinatedTableOrColumnFromLlmSuggestion() {
        CreateIndexRequest hallucinated = new CreateIndexRequest(
                "orders", List.of("customer_id", "non_existent_col"), List.of(), null, null, IndexMethod.BTREE);
        AiCoachResponseDto raw = new AiCoachResponseDto(
                false,
                "qwen2.5-coder:3b",
                "Diagnóstico",
                "Causa",
                "Crear índice.",
                hallucinated,
                null,
                List.of("PG-R02"));

        AiCoachResponseDto sanitized = validator.validateAndSanitize(sampleRequest(List.of()), raw);
        assertThat(sanitized.suggestedIndex()).isNull();
        assertThat(sanitized.recommendation()).contains("descartó una sugerencia de índice");

        CreateIndexRequest fakeTable = new CreateIndexRequest(
                "payments_ghost", List.of("customer_id"), List.of(), null, null, IndexMethod.BTREE);
        assertThat(validator.sanitizeSuggestedIndex(sandboxSchema(), fakeTable)).isNull();
    }

    @Test
    @DisplayName("E3: Construye fallback determinista con degradedMode=true si Ollama no responde")
    void buildsActionableDeterministicFallbackWithDegradedModeTrue() {
        CreateIndexRequest findingIdx = new CreateIndexRequest(
                "orders", List.of("customer_id"), List.of("total_amount"), null, null, IndexMethod.BTREE);
        DiagnosticFindingDto finding = new DiagnosticFindingDto(
                "PG-R04",
                "HIGH",
                "Seq Scan costoso en orders",
                "Leyó 640 bloques.",
                "Sin índice útil para customer_id.",
                "Crear índice covering (customer_id) INCLUDE (total_amount).",
                findingIdx,
                null);

        List<KnowledgeRule> rules =
                List.of(new KnowledgeRule("PG-R04", "Covering Index y Heap Fetches", "Evitar ida al Heap.", "..."));
        AiCoachResponseDto fallback =
                validator.buildFallbackResponse(sampleRequest(List.of(finding)), rules, "offline");

        assertThat(fallback.degradedMode()).isTrue();
        assertThat(fallback.diagnosis()).contains("PG-R04");
        assertThat(fallback.suggestedIndex()).isNotNull();
        assertThat(fallback.suggestedIndex().includeColumns()).containsExactly("total_amount");
        assertThat(fallback.citedRules()).containsExactly("PG-R04");
        assertThat(fallback.whyItHappened()).contains("¿Qué índice conviene crear?");
    }

    @Test
    @DisplayName("E4: Preserva dirección :desc en claves compuestas y predicado parcial")
    void preservesColonSortDirectionInKeyColumnsForCompoundAndPartialIndexes() {
        CreateIndexRequest compound = new CreateIndexRequest(
                "orders", List.of("customer_id", "created_at:desc"), List.of(), null, null, IndexMethod.BTREE);
        CreateIndexRequest sanitized = validator.sanitizeSuggestedIndex(sandboxSchema(), compound);
        assertThat(sanitized).isNotNull();
        assertThat(sanitized.keyColumns()).containsExactly("customer_id", "created_at:desc");

        DiagnosticFindingDto finding = new DiagnosticFindingDto(
                "PG-R03",
                "HIGH",
                "Prefijo invertido",
                "Leyó 100 bloques.",
                "Sin orden DESC.",
                "Crear índice.",
                compound,
                null);
        AiCoachResponseDto fallback =
                validator.buildFallbackResponse(sampleRequest(List.of(finding)), List.of(), "offline");
        assertThat(fallback.suggestedIndex()).isNotNull();
        assertThat(fallback.suggestedIndex().keyColumns()).containsExactly("customer_id", "created_at:desc");
    }
}
