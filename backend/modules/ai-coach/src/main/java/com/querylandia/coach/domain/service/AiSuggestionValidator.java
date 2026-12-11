package com.querylandia.coach.domain.service;

import com.querylandia.coach.domain.model.KnowledgeRule;
import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.IndexMethod;
import com.querylandia.contracts.TableSchemaDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validates LLM suggestions against real ql_sandbox schema metadata and constructs deterministic fallback answers.
 */
public class AiSuggestionValidator {

    public AiCoachResponseDto validateAndSanitize(AiCoachRequest request, AiCoachResponseDto rawLlmResponse) {
        if (rawLlmResponse == null) {
            return buildFallbackResponse(request, List.of(), "deterministic-fallback");
        }
        CreateIndexRequest sanitizedIndex = sanitizeSuggestedIndex(request.schema(), rawLlmResponse.suggestedIndex());
        boolean strippedHallucination = rawLlmResponse.suggestedIndex() != null && sanitizedIndex == null;

        String recommendation = nonBlankOrDefault(
                rawLlmResponse.recommendation(), "Revisar los predicados WHERE/ORDER BY y los índices sugeridos.");
        if (strippedHallucination) {
            recommendation = recommendation
                    + " (Nota de validación: se descartó una sugerencia de índice con tabla o columnas inexistentes en el esquema activo).";
        }

        List<String> citedRules = rawLlmResponse.citedRules().isEmpty()
                ? request.diagnostics().stream()
                        .map(DiagnosticFindingDto::ruleCode)
                        .distinct()
                        .toList()
                : rawLlmResponse.citedRules();

        return new AiCoachResponseDto(
                rawLlmResponse.degradedMode(),
                nonBlankOrDefault(rawLlmResponse.model(), "ollama"),
                nonBlankOrDefault(rawLlmResponse.diagnosis(), "Análisis del plan de ejecución PostgreSQL"),
                nonBlankOrDefault(
                        rawLlmResponse.whyItHappened(), "Evaluación basada en el plan EXPLAIN y estadísticas."),
                recommendation,
                sanitizedIndex,
                rawLlmResponse.suggestedSql(),
                citedRules);
    }

    public CreateIndexRequest sanitizeSuggestedIndex(List<TableSchemaDto> schema, CreateIndexRequest candidate) {
        if (candidate == null
                || candidate.table() == null
                || candidate.keyColumns() == null
                || candidate.keyColumns().isEmpty()) {
            return null;
        }
        if (schema == null || schema.isEmpty()) {
            return null;
        }
        String normalizedTable = stripSchemaPrefix(candidate.table());
        Map<String, Set<String>> allowedColumnsByTable = new LinkedHashMap<>();
        for (TableSchemaDto table : schema) {
            Set<String> cols = table.columns().stream()
                    .map(c -> c.name().toLowerCase(Locale.ROOT))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            allowedColumnsByTable.put(table.tableName().toLowerCase(Locale.ROOT), cols);
        }

        Set<String> tableColumns = allowedColumnsByTable.get(normalizedTable);
        if (tableColumns == null || tableColumns.isEmpty()) {
            return null;
        }
        List<String> rawInclude = candidate.includeColumns() == null ? List.of() : candidate.includeColumns();
        if (candidate.keyColumns().size() > 4 || rawInclude.size() > 6) {
            return null;
        }
        List<String> validKeys = normalizeAndVerifyKeyColumns(candidate.keyColumns(), tableColumns);
        if (validKeys == null || validKeys.isEmpty()) {
            return null;
        }
        List<String> validIncludes =
                rawInclude.isEmpty() ? List.of() : normalizeAndVerifyColumns(rawInclude, tableColumns);
        if (validIncludes == null) {
            return null;
        }

        String safePartialColumn = null;
        String safePartialValue = null;
        if (candidate.partialColumn() != null
                && !candidate.partialColumn().isBlank()
                && candidate.partialValue() != null
                && !candidate.partialValue().isBlank()) {
            String cleanPartial = stripColumnModifiers(candidate.partialColumn());
            if (tableColumns.contains(cleanPartial)) {
                safePartialColumn = cleanPartial;
                safePartialValue = candidate.partialValue().trim();
            }
        }

        return new CreateIndexRequest(
                normalizedTable,
                validKeys,
                validIncludes,
                safePartialColumn,
                safePartialValue,
                candidate.method() == null ? IndexMethod.BTREE : candidate.method());
    }

    public AiCoachResponseDto buildFallbackResponse(
            AiCoachRequest request, List<KnowledgeRule> matchedRules, String modelLabel) {
        List<DiagnosticFindingDto> findings = request.diagnostics();
        Set<String> uniqueRuleIds = new LinkedHashSet<>();
        findings.forEach(f -> uniqueRuleIds.add(f.ruleCode()));
        matchedRules.forEach(r -> uniqueRuleIds.add(r.ruleId()));
        List<String> ruleIds = List.copyOf(uniqueRuleIds);

        if (findings.isEmpty()) {
            String diagnosis = request.summary().hasSeqScan()
                    ? "Escaneo secuencial detectado (análisis automático del plan)"
                    : "Plan eficiente en " + request.summary().rootNodeType() + " (análisis automático del plan)";
            String why = request.summary().hasIndexOnlyScan()
                    ? "PostgreSQL resolvió la consulta con Index Only Scan leyendo solo "
                            + request.summary().totalSharedBlocks()
                            + " bloques gracias a un índice covering."
                    : "El motor utilizó "
                            + request.summary().rootNodeType()
                            + " con "
                            + request.summary().totalSharedBlocks()
                            + " bloques compartidos en "
                            + request.summary().executionTimeMs()
                            + " ms.";
            String rec = matchedRules.isEmpty()
                    ? "Mantener el plan actual y validar cambios comparando bloques leídos."
                    : matchedRules.getFirst().summary();
            return new AiCoachResponseDto(
                    true, modelLabel, diagnosis, why + formatQuestionNote(request), rec, null, null, ruleIds);
        }

        DiagnosticFindingDto primary = findings.getFirst();
        CreateIndexRequest validIndex = null;
        String suggestedSql = null;
        for (DiagnosticFindingDto f : findings) {
            if (validIndex == null && f.suggestedIndex() != null) {
                validIndex = sanitizeSuggestedIndex(request.schema(), f.suggestedIndex());
            }
            if (suggestedSql == null
                    && f.suggestedSql() != null
                    && !f.suggestedSql().isBlank()) {
                suggestedSql = f.suggestedSql();
            }
        }

        String extraRuleNote = matchedRules.stream()
                .filter(r -> r.ruleId().equals(primary.ruleCode()))
                .findFirst()
                .map(r -> " (" + r.title() + ").")
                .orElse(".");
        String questionNote = formatQuestionNote(request);

        return new AiCoachResponseDto(
                true,
                modelLabel,
                primary.title() + " [" + primary.ruleCode() + "]",
                primary.evidence() + " " + primary.explanation() + extraRuleNote + questionNote,
                primary.suggestedAction(),
                validIndex,
                suggestedSql,
                ruleIds);
    }

    private static String formatQuestionNote(AiCoachRequest request) {
        String q = request.userQuestion();
        if (q == null || q.isBlank()) {
            return "";
        }
        String cleanQ = q.trim();
        var s = request.summary();
        return " Respecto a tu consulta (\""
                + cleanQ
                + "\"): el plan actual usa "
                + s.rootNodeType()
                + " con "
                + s.totalSharedBlocks()
                + " bloques en "
                + s.executionTimeMs()
                + " ms"
                + (s.hasSort() ? ", incluye Sort en memoria/disco" : "")
                + (s.hasSeqScan() ? ", realiza Seq Scan sobre el Heap" : "")
                + (s.hasIndexOnlyScan() ? " y ya opera con Index Only Scan" : "")
                + ".";
    }

    private static List<String> normalizeAndVerifyKeyColumns(List<String> rawCols, Set<String> allowedCols) {
        List<String> normalized = new ArrayList<>(rawCols.size());
        for (String col : rawCols) {
            if (col == null) {
                return null;
            }
            String[] parts = col.trim().split(":", 2);
            String clean = stripColumnModifiers(parts[0]);
            if (!allowedCols.contains(clean)) {
                return null;
            }
            if (parts.length == 2) {
                String dir = parts[1].trim().toLowerCase(Locale.ROOT);
                if ("asc".equals(dir) || "desc".equals(dir)) {
                    normalized.add(clean + ":" + dir);
                    continue;
                }
            }
            normalized.add(clean);
        }
        return List.copyOf(normalized);
    }

    private static List<String> normalizeAndVerifyColumns(List<String> rawCols, Set<String> allowedCols) {
        List<String> normalized = new ArrayList<>(rawCols.size());
        for (String col : rawCols) {
            if (col == null) {
                return null;
            }
            String clean = stripColumnModifiers(col);
            if (!allowedCols.contains(clean)) {
                return null;
            }
            normalized.add(clean);
        }
        return List.copyOf(normalized);
    }

    private static String stripColumnModifiers(String rawCol) {
        String c = rawCol.trim().toLowerCase(Locale.ROOT);
        int dot = c.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < c.length()) {
            c = c.substring(dot + 1);
        }
        c = c.replace("\"", "").split("\\s+")[0];
        return c;
    }

    private static String stripSchemaPrefix(String rawTable) {
        String t = rawTable.trim().toLowerCase(Locale.ROOT).replace("\"", "");
        int dot = t.lastIndexOf('.');
        return (dot >= 0 && dot + 1 < t.length()) ? t.substring(dot + 1) : t;
    }

    private static String nonBlankOrDefault(String val, String fallback) {
        return (val == null || val.isBlank()) ? fallback : val.trim();
    }
}
