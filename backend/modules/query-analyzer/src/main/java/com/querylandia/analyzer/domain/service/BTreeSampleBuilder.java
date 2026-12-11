package com.querylandia.analyzer.domain.service;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.IndexStatsSnapshot;
import com.querylandia.analyzer.domain.model.PhysicalBTreeSnapshot;
import com.querylandia.contracts.BTreeEdgeDto;
import com.querylandia.contracts.BTreeNodeDto;
import com.querylandia.contracts.BTreeVisualizationDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds a physical B+Tree visualization from pageinspect pages when available,
 * or falls back transparently to a representative 3-level tree from pg_indexes and pg_stats.
 */
public class BTreeSampleBuilder {

    private static final Pattern RANGE_OP = Pattern.compile("(>=|<=|<>|>|<|BETWEEN)");
    private static final Pattern NON_SARGABLE = Pattern.compile(
            "\\b(EXTRACT|DATE_TRUNC|LOWER|UPPER|TRIM|COALESCE)\\s*\\(|\\b[a-z_][a-z0-9_]*\\s*[+\\-*/]\\s*\\d+(?:\\.\\d+)?\\s*=",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LITERAL_TOKEN = Pattern.compile("=\\s*('[^']+'|\\d+(?:\\.\\d+)?)");

    public BTreeVisualizationDto build(ExplainNode rootPlan, IndexStatsSnapshot stats, String sql) {
        ExplainNode targetScan = findTargetScanNode(rootPlan, stats.tableName());
        Classification classification = classify(targetScan, stats, sql == null ? "" : sql);

        PhysicalBTreeSnapshot physical = stats.physicalSnapshot();
        if (physical != null && physical.root() != null && !physical.leaves().isEmpty()) {
            return buildFromPhysicalPages(stats, physical, classification, sql == null ? "" : sql);
        }

        return buildRepresentativeTree(stats, classification, sql == null ? "" : sql);
    }

    private BTreeVisualizationDto buildFromPhysicalPages(
            IndexStatsSnapshot stats, PhysicalBTreeSnapshot phys, Classification classification, String sql) {
        boolean highlightActive =
                !"NO_INDEX".equals(classification.mode()) && !"INDEX_BYPASSED".equals(classification.mode());
        boolean isRange = "INDEX_SCAN_RANGE".equals(classification.mode());

        List<BTreeNodeDto> nodes = new ArrayList<>();
        List<BTreeEdgeDto> edges = new ArrayList<>();

        List<PhysicalBTreeSnapshot.PhysicalPage> branches = phys.branches();
        List<PhysicalBTreeSnapshot.PhysicalPage> leaves = phys.leaves();

        PhysicalBTreeSnapshot.PhysicalPage rootPage = phys.root();
        List<String> rootKeys = truncateKeyList(rootPage.keys());
        String rootBadge = "Blk #" + rootPage.blockNumber() + " · " + rootPage.liveItems() + " ptrs";
        nodes.add(new BTreeNodeDto("root", 0, rootKeys, highlightActive, rootBadge));

        if (!branches.isEmpty()) {
            int activeBranchIdx = pickActiveIndex(sql, classification.mode(), isRange, branches.size());
            int leavesPerBranch = Math.max(1, (int) Math.ceil(leaves.size() / (double) branches.size()));
            List<Boolean> leafHighlights = new ArrayList<>(leaves.size());

            for (int i = 0; i < branches.size(); i++) {
                PhysicalBTreeSnapshot.PhysicalPage br = branches.get(i);
                String bId = "b" + (i + 1);
                boolean bHi = highlightActive && (i == activeBranchIdx || isRange);
                nodes.add(new BTreeNodeDto(
                        bId,
                        1,
                        truncateKeyList(br.keys()),
                        bHi,
                        "Blk #" + br.blockNumber() + " · " + br.liveItems() + " ptrs"));
                edges.add(new BTreeEdgeDto("root", bId, bHi, false));

                int startLeaf = i * leavesPerBranch;
                int endLeaf = Math.min(leaves.size(), startLeaf + leavesPerBranch);
                for (int l = startLeaf; l < endLeaf; l++) {
                    String lId = "l" + (l + 1);
                    boolean lHi = bHi && (isRange || l == startLeaf);
                    while (leafHighlights.size() <= l) {
                        leafHighlights.add(false);
                    }
                    leafHighlights.set(l, lHi);
                    edges.add(new BTreeEdgeDto(bId, lId, lHi, false));
                }
            }

            addPhysicalLeafNodesAndSiblingEdges(leaves, leafHighlights, isRange, nodes, edges);
        } else {
            // 2-level physical B+Tree (Root points directly to Leaves) or 1-level single-page B+Tree
            int activeLeafIdx = pickActiveIndex(sql, classification.mode(), isRange, leaves.size());
            List<Boolean> leafHighlights = new ArrayList<>(leaves.size());
            for (int l = 0; l < leaves.size(); l++) {
                String lId = "l" + (l + 1);
                boolean lHi = highlightActive
                        && (isRange
                                ? (l == activeLeafIdx || l == Math.min(leaves.size() - 1, activeLeafIdx + 1))
                                : l == activeLeafIdx);
                leafHighlights.add(lHi);
                edges.add(new BTreeEdgeDto("root", lId, lHi, false));
            }
            addPhysicalLeafNodesAndSiblingEdges(leaves, leafHighlights, isRange, nodes, edges);
        }

        return new BTreeVisualizationDto(
                stats.tableName(),
                stats.hasIndex() ? stats.indexName() : null,
                stats.keyColumns(),
                stats.includedColumns(),
                stats.partialPredicate(),
                classification.mode(),
                classification.reason(),
                stats.heapPages(),
                stats.estimatedRows(),
                phys.treeHeight(),
                round3(stats.correlation()),
                round2(stats.nDistinct()),
                List.copyOf(nodes),
                List.copyOf(edges),
                stats.availableIndexes(),
                phys.source(),
                phys.rootBlock(),
                phys.totalIndexPages());
    }

    private static void addPhysicalLeafNodesAndSiblingEdges(
            List<PhysicalBTreeSnapshot.PhysicalPage> leaves,
            List<Boolean> leafHighlights,
            boolean isRange,
            List<BTreeNodeDto> nodes,
            List<BTreeEdgeDto> edges) {
        for (int i = 0; i < leaves.size(); i++) {
            PhysicalBTreeSnapshot.PhysicalPage leaf = leaves.get(i);
            boolean lHi = i < leafHighlights.size() && leafHighlights.get(i);
            StringBuilder badge = new StringBuilder();
            badge.append("Blk #")
                    .append(leaf.blockNumber())
                    .append(" · ")
                    .append(leaf.liveItems())
                    .append(" items");
            if (leaf.sampleTid() != null && !leaf.sampleTid().isBlank()) {
                badge.append(" · ").append(leaf.sampleTid());
            }
            nodes.add(new BTreeNodeDto("l" + (i + 1), 2, truncateKeyList(leaf.keys()), lHi, badge.toString()));
        }
        for (int i = 0; i < leaves.size() - 1; i++) {
            boolean leftHi = i < leafHighlights.size() && leafHighlights.get(i);
            boolean rightHi = (i + 1) < leafHighlights.size() && leafHighlights.get(i + 1);
            edges.add(new BTreeEdgeDto("l" + (i + 1), "l" + (i + 2), isRange && leftHi && rightHi, true));
        }
    }

    private BTreeVisualizationDto buildRepresentativeTree(
            IndexStatsSnapshot stats, Classification classification, String sql) {
        int height = computeEstimatedHeight(stats.estimatedRows());
        List<String> values = resolveSampleKeys(stats.sampleValues());

        List<List<String>> leafKeyPairs = List.of(
                List.of(values.get(0), values.get(1)),
                List.of(values.get(2), values.get(3)),
                List.of(values.get(4), values.get(5)),
                List.of(values.get(6), values.get(7)),
                List.of(values.get(8), values.get(9)),
                List.of(values.get(10), values.get(11)));

        List<String> branch1Keys = List.of(leafKeyPairs.get(1).getFirst());
        List<String> branch2Keys = List.of(leafKeyPairs.get(3).getFirst());
        List<String> branch3Keys = List.of(leafKeyPairs.get(5).getFirst());
        List<String> rootKeys =
                List.of(leafKeyPairs.get(2).getFirst(), leafKeyPairs.get(4).getFirst());

        boolean highlightActive =
                !"NO_INDEX".equals(classification.mode()) && !"INDEX_BYPASSED".equals(classification.mode());
        boolean isRange = "INDEX_SCAN_RANGE".equals(classification.mode());

        int activeBranchIdx = pickActiveBranch(sql, classification.mode(), isRange);
        boolean highlightRoot = highlightActive;
        boolean b1Hi = highlightActive && (activeBranchIdx == 1 || isRange);
        boolean b2Hi = highlightActive && (activeBranchIdx == 2 || isRange);
        boolean b3Hi = highlightActive && (activeBranchIdx == 3);

        boolean l1Hi = b1Hi;
        boolean l2Hi = b1Hi || (isRange && highlightActive);
        boolean l3Hi = b2Hi;
        boolean l4Hi = b2Hi && isRange;
        boolean l5Hi = b3Hi;
        boolean l6Hi = b3Hi && isRange;

        String leafBadge = switch (classification.mode()) {
            case "INDEX_ONLY_SCAN" -> "All-Visible VM (0 Heap)";
            case "INDEX_SCAN_EQ", "INDEX_SCAN_RANGE" -> "TID -> Heap Fetch";
            case "INDEX_BYPASSED" -> "Ignorado por Planner";
            default -> "Sin B+Tree activo";
        };

        List<BTreeNodeDto> nodes = List.of(
                new BTreeNodeDto("root", 0, rootKeys, highlightRoot, "Root (Pág. 0)"),
                new BTreeNodeDto("b1", 1, branch1Keys, b1Hi, null),
                new BTreeNodeDto("b2", 1, branch2Keys, b2Hi, null),
                new BTreeNodeDto("b3", 1, branch3Keys, b3Hi, null),
                new BTreeNodeDto("l1", 2, leafKeyPairs.get(0), l1Hi, l1Hi ? leafBadge : null),
                new BTreeNodeDto("l2", 2, leafKeyPairs.get(1), l2Hi, l2Hi ? leafBadge : null),
                new BTreeNodeDto("l3", 2, leafKeyPairs.get(2), l3Hi, l3Hi ? leafBadge : null),
                new BTreeNodeDto("l4", 2, leafKeyPairs.get(3), l4Hi, l4Hi ? leafBadge : null),
                new BTreeNodeDto("l5", 2, leafKeyPairs.get(4), l5Hi, l5Hi ? leafBadge : null),
                new BTreeNodeDto("l6", 2, leafKeyPairs.get(5), l6Hi, l6Hi ? leafBadge : null));

        List<BTreeEdgeDto> edges = List.of(
                new BTreeEdgeDto("root", "b1", b1Hi, false),
                new BTreeEdgeDto("root", "b2", b2Hi, false),
                new BTreeEdgeDto("root", "b3", b3Hi, false),
                new BTreeEdgeDto("b1", "l1", l1Hi, false),
                new BTreeEdgeDto("b1", "l2", l2Hi, false),
                new BTreeEdgeDto("b2", "l3", l3Hi, false),
                new BTreeEdgeDto("b2", "l4", l4Hi, false),
                new BTreeEdgeDto("b3", "l5", l5Hi, false),
                new BTreeEdgeDto("b3", "l6", l6Hi, false),
                new BTreeEdgeDto("l1", "l2", isRange && l1Hi && l2Hi, true),
                new BTreeEdgeDto("l2", "l3", isRange && l2Hi && l3Hi, true),
                new BTreeEdgeDto("l3", "l4", isRange && l3Hi && l4Hi, true),
                new BTreeEdgeDto("l4", "l5", false, true),
                new BTreeEdgeDto("l5", "l6", false, true));

        return new BTreeVisualizationDto(
                stats.tableName(),
                stats.hasIndex() ? stats.indexName() : null,
                stats.keyColumns(),
                stats.includedColumns(),
                stats.partialPredicate(),
                classification.mode(),
                classification.reason(),
                stats.heapPages(),
                stats.estimatedRows(),
                height,
                round3(stats.correlation()),
                round2(stats.nDistinct()),
                nodes,
                edges,
                stats.availableIndexes(),
                "PG_STATS",
                null,
                null);
    }

    private Classification classify(ExplainNode scanNode, IndexStatsSnapshot stats, String sql) {
        if (!stats.hasIndex()) {
            return new Classification(
                    "NO_INDEX",
                    "La tabla " + stats.tableName() + " no tiene un índice B-Tree seleccionado para esta consulta.");
        }
        String nodeType = scanNode != null ? scanNode.nodeType() : "";
        String childIdx = scanNode == null
                ? null
                : scanNode.children().stream()
                        .map(ExplainNode::indexName)
                        .filter(n -> n != null && !n.isBlank())
                        .findFirst()
                        .orElse(null);
        String childCond = scanNode == null
                ? null
                : scanNode.children().stream()
                        .map(ExplainNode::indexCond)
                        .filter(c -> c != null && !c.isBlank())
                        .findFirst()
                        .orElse(null);
        String indexUsed = scanNode != null && scanNode.indexName() != null ? scanNode.indexName() : childIdx;
        boolean sameIndex = indexUsed != null && indexUsed.equalsIgnoreCase(stats.indexName());

        if ("Index Only Scan".equals(nodeType) && sameIndex) {
            return new Classification(
                    "INDEX_ONLY_SCAN",
                    "Index Only Scan sobre "
                            + stats.indexName()
                            + ": todas las columnas requeridas están en el índice (Visibility Map evita lecturas al Heap).");
        }

        if (("Index Scan".equals(nodeType) || "Bitmap Index Scan".equals(nodeType)) && sameIndex) {
            String cond = scanNode.indexCond() != null ? scanNode.indexCond() : sql;
            if (RANGE_OP.matcher(cond).find()) {
                return new Classification(
                        "INDEX_SCAN_RANGE",
                        "Index Scan por rango sobre "
                                + stats.indexName()
                                + ": desciende del Root al primer Leaf coincidente y recorre hojas contiguas (↔) vía Index Cond.");
            }
            return new Classification(
                    "INDEX_SCAN_EQ",
                    "Index Scan por igualdad sobre "
                            + stats.indexName()
                            + ": búsqueda O(log N) directa al Leaf y fetch puntual al Heap por TID.");
        }

        if ("Bitmap Heap Scan".equals(nodeType) && sameIndex) {
            String lowerSql = sql.toLowerCase(Locale.ROOT);
            boolean missingLeadCol = !stats.keyColumns().isEmpty()
                    && !lowerSql.contains(stats.keyColumns().getFirst().toLowerCase(Locale.ROOT));
            if (missingLeadCol) {
                return new Classification(
                        "INDEX_BYPASSED",
                        "Prefijo izquierdo perdido en "
                                + stats.indexName()
                                + " ("
                                + String.join(", ", stats.keyColumns())
                                + "): PostgreSQL recorre páginas de hojas vía Bitmap Index Scan + reordenamiento en Heap.");
            }
            String cond = childCond != null ? childCond : sql;
            if (RANGE_OP.matcher(cond).find()) {
                return new Classification(
                        "INDEX_SCAN_RANGE",
                        "Bitmap Scan por rango sobre "
                                + stats.indexName()
                                + ": combina hojas contiguas coincidiendo con el predicado antes de visitar el Heap.");
            }
            return new Classification(
                    "INDEX_SCAN_EQ",
                    "Bitmap Scan por igualdad sobre "
                            + stats.indexName()
                            + ": combina punteros TID coincidiendo en hojas del B-Tree antes del Heap.");
        }

        if ("Seq Scan".equals(nodeType) || (indexUsed != null && !sameIndex)) {
            if (NON_SARGABLE.matcher(sql).find()) {
                return new Classification(
                        "INDEX_BYPASSED",
                        "El índice "
                                + stats.indexName()
                                + " fue ignorado (Seq Scan) por una expresión no-SARGable o transformación sobre columna indexada.");
            }
            if (indexUsed != null && !sameIndex) {
                return new Classification(
                        "INDEX_BYPASSED",
                        "El planificador eligió "
                                + indexUsed
                                + " en lugar de "
                                + stats.indexName()
                                + " (posible desajuste de prefijo izquierdo o mayor costo estimado).");
            }
            return new Classification(
                    "INDEX_BYPASSED",
                    "PostgreSQL optó por Seq Scan ignorando "
                            + stats.indexName()
                            + " (prefijo izquierdo ausente o baja selectividad estimada).");
        }

        return new Classification(
                "INDEX_BYPASSED",
                "Índice " + stats.indexName()
                        + " disponible en catálogo, sin recorrido B+Tree activo en el nodo elegido.");
    }

    private ExplainNode findTargetScanNode(ExplainNode root, String tableName) {
        if (root == null) {
            return null;
        }
        List<ExplainNode> all = new ArrayList<>();
        flatten(root, all);
        for (ExplainNode n : all) {
            if (matchesTable(n, tableName) && isIndexScanNode(n.nodeType())) {
                return n;
            }
        }
        for (ExplainNode n : all) {
            if (matchesTable(n, tableName) && isScanNode(n.nodeType())) {
                return n;
            }
        }
        for (ExplainNode n : all) {
            if (isScanNode(n.nodeType())) {
                return n;
            }
        }
        return root;
    }

    private static boolean matchesTable(ExplainNode n, String tableName) {
        return tableName != null && !tableName.isBlank() && tableName.equalsIgnoreCase(n.relationName());
    }

    private static boolean isIndexScanNode(String nodeType) {
        return "Index Only Scan".equals(nodeType)
                || "Index Scan".equals(nodeType)
                || "Bitmap Index Scan".equals(nodeType);
    }

    private static boolean isScanNode(String nodeType) {
        return isIndexScanNode(nodeType) || "Seq Scan".equals(nodeType) || "Bitmap Heap Scan".equals(nodeType);
    }

    private static void flatten(ExplainNode node, List<ExplainNode> out) {
        out.add(node);
        for (ExplainNode child : node.children()) {
            flatten(child, out);
        }
    }

    private static int computeEstimatedHeight(long estimatedRows) {
        long safeRows = Math.max(100L, estimatedRows);
        int raw = (int) Math.ceil(Math.log(safeRows) / Math.log(100.0));
        return Math.max(2, Math.min(4, raw));
    }

    private static int pickActiveBranch(String sql, String mode, boolean isRange) {
        if (isRange) {
            return 1;
        }
        if ("NO_INDEX".equals(mode) || "INDEX_BYPASSED".equals(mode)) {
            return 0;
        }
        if (sql == null) {
            return 2;
        }
        Matcher m = LITERAL_TOKEN.matcher(sql);
        if (m.find()) {
            int hash = Math.abs(m.group(1).toUpperCase(Locale.ROOT).hashCode());
            return 1 + (hash % 3);
        }
        return 2;
    }

    private static int pickActiveIndex(String sql, String mode, boolean isRange, int size) {
        if (size <= 1 || isRange || "NO_INDEX".equals(mode) || "INDEX_BYPASSED".equals(mode)) {
            return 0;
        }
        if (sql != null) {
            Matcher m = LITERAL_TOKEN.matcher(sql);
            if (m.find()) {
                return Math.abs(m.group(1).toUpperCase(Locale.ROOT).hashCode()) % size;
            }
        }
        return Math.min(1, size - 1);
    }

    private static List<String> resolveSampleKeys(List<String> rawSamples) {
        if (rawSamples == null || rawSamples.isEmpty()) {
            return List.of("10", "85", "180", "260", "410", "590", "760", "980", "1240", "1510", "1780", "1990");
        }
        List<String> out = new ArrayList<>(12);
        int n = rawSamples.size();
        for (int i = 0; i < 12; i++) {
            int idx = (int) Math.floor((i * (n - 1.0)) / 11.0);
            String val = rawSamples.get(Math.min(n - 1, Math.max(0, idx)));
            out.add(truncateKey(val));
        }
        return List.copyOf(out);
    }

    private static List<String> truncateKeyList(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return List.of("?");
        }
        return keys.stream().map(BTreeSampleBuilder::truncateKey).toList();
    }

    private static String truncateKey(String val) {
        if (val == null) {
            return "?";
        }
        String trimmed = val.trim();
        return trimmed.length() > 14 ? trimmed.substring(0, 13) + "…" : trimmed;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private record Classification(String mode, String reason) {}
}
