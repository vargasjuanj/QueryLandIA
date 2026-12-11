package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.domain.exception.SqlExecutionException;
import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.ExplainSummary;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Parses PostgreSQL EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) output using Jackson 3 (tools.jackson).
 */
@Component
public class ExplainJsonParser {

    private final ObjectMapper objectMapper;

    public ExplainJsonParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedExplain parse(String rawPlanJson) {
        try {
            JsonNode root = objectMapper.readTree(rawPlanJson);
            JsonNode envelope = root.isArray() && !root.isEmpty() ? root.get(0) : root;
            JsonNode planNode = envelope.path("Plan");
            if (planNode.isMissingNode()) {
                throw new SqlExecutionException("Respuesta EXPLAIN JSON inválida: falta el nodo raíz 'Plan'.");
            }

            double planningTime = envelope.path("Planning Time").asDouble(0.0);
            double executionTime = envelope.path("Execution Time").asDouble(0.0);

            AtomicInteger seq = new AtomicInteger(1);
            MutableTotals totals = new MutableTotals();
            ExplainNode rawTree = buildNode(planNode, seq, totals);

            double maxExclusiveTime = findMaxExclusiveTime(rawTree);
            long maxExclusiveBlocks = findMaxExclusiveBlocks(rawTree);
            long totalBlocks = rawTree.totalBlocks();

            ExplainNode enrichedTree =
                    decorateBadges(rawTree, maxExclusiveTime, maxExclusiveBlocks, Math.max(1L, totalBlocks));

            ExplainSummary summary = new ExplainSummary(
                    round2(planningTime),
                    round2(executionTime),
                    rawTree.sharedHitBlocks(),
                    rawTree.sharedReadBlocks(),
                    totalBlocks,
                    totals.rowsRemoved.get(),
                    totals.heapFetches.get(),
                    rawTree.nodeType(),
                    totals.hasSeqScan.get(),
                    totals.hasSort.get(),
                    totals.hasIndexOnlyScan.get());

            return new ParsedExplain(summary, enrichedTree);
        } catch (SqlExecutionException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SqlExecutionException("No se pudo parsear el plan EXPLAIN JSON: " + ex.getMessage(), ex);
        }
    }

    private ExplainNode buildNode(JsonNode json, AtomicInteger seq, MutableTotals totals) {
        String id = "node-" + seq.getAndIncrement();
        String nodeType = json.path("Node Type").asString("Unknown");
        String relationName = nullableText(json, "Relation Name");
        String indexName = nullableText(json, "Index Name");
        String alias = nullableText(json, "Alias");
        double startupCost = json.path("Startup Cost").asDouble(0.0);
        double totalCost = json.path("Total Cost").asDouble(0.0);
        long planRows = json.path("Plan Rows").asLong(0L);
        long actualRows = json.path("Actual Rows").asLong(0L);
        long actualLoops = Math.max(1L, json.path("Actual Loops").asLong(1L));
        double totalTimeScaled = json.path("Actual Total Time").asDouble(0.0) * actualLoops;
        long sharedHit = json.path("Shared Hit Blocks").asLong(0L);
        long sharedRead = json.path("Shared Read Blocks").asLong(0L);
        long heapFetches = json.path("Heap Fetches").asLong(0L);
        long rowsRemoved = json.path("Rows Removed by Filter").asLong(0L);
        String indexCond = nullableText(json, "Index Cond");
        String filter = nullableText(json, "Filter");
        String joinFilter = nullableText(json, "Join Filter");
        String sortSpaceType = nullableText(json, "Sort Space Type");

        List<String> sortKey = new ArrayList<>();
        JsonNode sortKeyNode = json.path("Sort Key");
        if (sortKeyNode.isArray()) {
            for (JsonNode item : sortKeyNode) {
                sortKey.add(item.asString(""));
            }
        }

        if ("Seq Scan".equals(nodeType)) {
            totals.hasSeqScan.set(true);
        } else if ("Sort".equals(nodeType)) {
            totals.hasSort.set(true);
        } else if ("Index Only Scan".equals(nodeType)) {
            totals.hasIndexOnlyScan.set(true);
        }
        totals.rowsRemoved.addAndGet(rowsRemoved);
        totals.heapFetches.addAndGet(heapFetches);

        List<ExplainNode> children = new ArrayList<>();
        double childTimeSum = 0.0;
        long childBlocksSum = 0L;
        JsonNode plansNode = json.path("Plans");
        if (plansNode.isArray()) {
            for (JsonNode childJson : plansNode) {
                ExplainNode child = buildNode(childJson, seq, totals);
                children.add(child);
                childTimeSum += child.actualTotalTimeMs();
                childBlocksSum += child.totalBlocks();
            }
        }

        double exclusiveTime = Math.max(0.0, totalTimeScaled - childTimeSum);
        long nodeTotalBlocks = sharedHit + sharedRead;
        long exclusiveBlocks = Math.max(0L, nodeTotalBlocks - childBlocksSum);

        return new ExplainNode(
                id,
                nodeType,
                relationName,
                indexName,
                alias,
                round2(startupCost),
                round2(totalCost),
                planRows,
                actualRows,
                actualLoops,
                round2(totalTimeScaled),
                round2(exclusiveTime),
                sharedHit,
                sharedRead,
                exclusiveBlocks,
                heapFetches,
                rowsRemoved,
                indexCond,
                filter,
                joinFilter,
                List.copyOf(sortKey),
                sortSpaceType,
                List.of(),
                List.copyOf(children));
    }

    private ExplainNode decorateBadges(ExplainNode node, double maxExTime, long maxExBlocks, long rootTotalBlocks) {
        List<String> badges = new ArrayList<>();
        if (maxExBlocks > 0
                && node.exclusiveSharedBlocks() == maxExBlocks
                && (node.exclusiveSharedBlocks() * 1.0 / rootTotalBlocks) >= 0.20) {
            badges.add("Most I/O");
        }
        if (maxExTime > 0 && node.exclusiveTimeMs() == maxExTime && maxExTime >= 0.1) {
            badges.add("Slowest");
        }
        long evaluated = node.actualRows() + node.rowsRemovedByFilter();
        if (node.rowsRemovedByFilter() > 0 && evaluated > 0) {
            double ratio = (node.rowsRemovedByFilter() * 1.0) / evaluated;
            if (ratio >= 0.50) {
                badges.add("Filter Waste");
            }
        }
        if (node.actualRows() > 0 && node.planRows() > 0) {
            double factor =
                    Math.max((node.actualRows() * 1.0) / node.planRows(), (node.planRows() * 1.0) / node.actualRows());
            if (factor >= 10.0) {
                badges.add("Bad Estimate");
            }
        }
        if ("Disk".equalsIgnoreCase(node.sortSpaceType())) {
            badges.add("Disk Spill");
        }
        if ("Index Only Scan".equals(node.nodeType()) && node.heapFetches() == 0) {
            badges.add("Index-Only Clean");
        }

        List<ExplainNode> decoratedChildren = node.children().stream()
                .map(c -> decorateBadges(c, maxExTime, maxExBlocks, rootTotalBlocks))
                .toList();

        return new ExplainNode(
                node.id(),
                node.nodeType(),
                node.relationName(),
                node.indexName(),
                node.alias(),
                node.startupCost(),
                node.totalCost(),
                node.planRows(),
                node.actualRows(),
                node.actualLoops(),
                node.actualTotalTimeMs(),
                node.exclusiveTimeMs(),
                node.sharedHitBlocks(),
                node.sharedReadBlocks(),
                node.exclusiveSharedBlocks(),
                node.heapFetches(),
                node.rowsRemovedByFilter(),
                node.indexCond(),
                node.filter(),
                node.joinFilter(),
                node.sortKey(),
                node.sortSpaceType(),
                List.copyOf(badges),
                decoratedChildren);
    }

    private double findMaxExclusiveTime(ExplainNode node) {
        double max = node.exclusiveTimeMs();
        for (ExplainNode c : node.children()) {
            max = Math.max(max, findMaxExclusiveTime(c));
        }
        return max;
    }

    private long findMaxExclusiveBlocks(ExplainNode node) {
        long max = node.exclusiveSharedBlocks();
        for (ExplainNode c : node.children()) {
            max = Math.max(max, findMaxExclusiveBlocks(c));
        }
        return max;
    }

    private static String nullableText(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return (child == null || child.isNull()) ? null : child.asString();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static final class MutableTotals {
        final AtomicLong rowsRemoved = new AtomicLong();
        final AtomicLong heapFetches = new AtomicLong();
        final AtomicBoolean hasSeqScan = new AtomicBoolean();
        final AtomicBoolean hasSort = new AtomicBoolean();
        final AtomicBoolean hasIndexOnlyScan = new AtomicBoolean();
    }

    public record ParsedExplain(ExplainSummary summary, ExplainNode planTree) {}
}
