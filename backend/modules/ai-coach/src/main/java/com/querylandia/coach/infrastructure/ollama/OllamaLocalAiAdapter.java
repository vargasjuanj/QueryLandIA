package com.querylandia.coach.infrastructure.ollama;

import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.coach.infrastructure.config.OllamaProperties;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.IndexMethod;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * RestClient adapter for local Ollama (/api/chat and /api/tags) with think=false and structured JSON output.
 */
public class OllamaLocalAiAdapter implements LlmClientPort {

    private static final Logger log = LoggerFactory.getLogger(OllamaLocalAiAdapter.class);
    private static final List<String> THINKING_MODEL_PREFIXES =
            List.of("qwen3", "deepseek-r1", "qwq", "gpt-oss", "phi4-reasoning");

    private final RestClient restClient;
    private final RestClient healthRestClient;
    private final OllamaProperties properties;
    private final ObjectMapper objectMapper;

    public OllamaLocalAiAdapter(
            RestClient restClient,
            RestClient healthRestClient,
            OllamaProperties properties,
            ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.healthRestClient = healthRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<AiCoachResponseDto> generateCoaching(String systemPrompt, String userPrompt, String model) {
        String targetModel = (model == null || model.isBlank()) ? properties.model() : model;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", targetModel);
            payload.put("stream", false);
            payload.put("keep_alive", "15m");
            if (supportsThinking(targetModel)) {
                payload.put("think", false);
            }
            payload.put("options", Map.of("temperature", 0.1, "num_ctx", 2048, "num_predict", 480));
            payload.put(
                    "messages",
                    List.of(
                            Map.of("role", "system", "content", systemPrompt),
                            Map.of("role", "user", "content", userPrompt)));
            payload.put("format", responseJsonSchema());

            String body = restClient
                    .post()
                    .uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            if (body == null || body.isBlank()) {
                return Optional.empty();
            }

            JsonNode root = objectMapper.readTree(body);
            String content = root.path("message").path("content").asString("");
            if (content.isBlank()) {
                return Optional.empty();
            }

            JsonNode parsed = objectMapper.readTree(content);
            CreateIndexRequest suggestedIndex = parseSuggestedIndex(parsed.path("suggestedIndex"));
            List<String> citedRules = parseStringList(parsed.path("citedRules"));
            String suggestedSql = nullableString(parsed.path("suggestedSql"));

            return Optional.of(new AiCoachResponseDto(
                    false,
                    targetModel,
                    parsed.path("diagnosis").asString(""),
                    parsed.path("whyItHappened").asString(""),
                    parsed.path("recommendation").asString(""),
                    suggestedIndex,
                    suggestedSql,
                    citedRules));
        } catch (Exception ex) {
            log.warn("Ollama /api/chat failed for model '{}': {}", targetModel, ex.getMessage());
            return Optional.empty();
        }
    }

    static boolean supportsThinking(String model) {
        if (model == null || model.isBlank()) {
            return false;
        }
        String normalized = model.trim().toLowerCase(Locale.ROOT);
        for (String prefix : THINKING_MODEL_PREFIXES) {
            if (normalized.contains(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isAvailable() {
        try {
            String tags = healthRestClient.get().uri("/api/tags").retrieve().body(String.class);
            return tags != null && tags.contains("models");
        } catch (Exception ex) {
            return false;
        }
    }

    @Override
    public String configuredModel() {
        return properties.model();
    }

    private CreateIndexRequest parseSuggestedIndex(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || !node.isObject()) {
            return null;
        }
        String table = nullableString(node.path("table"));
        List<String> keyColumns = parseStringList(node.path("keyColumns"));
        if (table == null || keyColumns.isEmpty()) {
            return null;
        }
        List<String> includeColumns = parseStringList(node.path("includeColumns"));
        String partialColumn = nullableString(node.path("partialColumn"));
        String partialValue = nullableString(node.path("partialValue"));
        String methodRaw = nullableString(node.path("method"));
        if (methodRaw == null) {
            methodRaw = nullableString(node.path("indexMethod"));
        }
        IndexMethod method = parseMethod(methodRaw);
        return new CreateIndexRequest(table, keyColumns, includeColumns, partialColumn, partialValue, method);
    }

    private static IndexMethod parseMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return IndexMethod.BTREE;
        }
        try {
            return IndexMethod.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return IndexMethod.BTREE;
        }
    }

    private static List<String> parseStringList(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (JsonNode item : arrayNode) {
            if (!item.isNull()) {
                String v = item.asString("").trim();
                if (!v.isEmpty()) {
                    list.add(v);
                }
            }
        }
        return List.copyOf(list);
    }

    private static String nullableString(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String val = node.asString("").trim();
        return (val.isEmpty() || "null".equalsIgnoreCase(val)) ? null : val;
    }

    private static Map<String, Object> responseJsonSchema() {
        Map<String, Object> indexSchema = Map.of(
                "type",
                "object",
                "properties",
                Map.of(
                        "table", Map.of("type", "string"),
                        "keyColumns", Map.of("type", "array", "items", Map.of("type", "string")),
                        "includeColumns", Map.of("type", "array", "items", Map.of("type", "string")),
                        "partialColumn", Map.of("type", List.of("string", "null")),
                        "partialValue", Map.of("type", List.of("string", "null")),
                        "method", Map.of("type", "string")),
                "required",
                List.of("table", "keyColumns"));

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("diagnosis", Map.of("type", "string"));
        properties.put("whyItHappened", Map.of("type", "string"));
        properties.put("recommendation", Map.of("type", "string"));
        properties.put("suggestedSql", Map.of("type", List.of("string", "null")));
        properties.put("citedRules", Map.of("type", "array", "items", Map.of("type", "string")));
        properties.put("suggestedIndex", Map.of("anyOf", List.of(indexSchema, Map.of("type", "null"))));

        return Map.of(
                "type",
                "object",
                "properties",
                properties,
                "required",
                List.of("diagnosis", "whyItHappened", "recommendation", "citedRules"));
    }
}
