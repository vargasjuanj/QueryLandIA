import {
  BTreeEdgeDto,
  BTreeNodeDto,
  BTreeVisualizationDto,
  ExplainPlanNodeDto,
} from '../../models/querylandia.models';
import { flattenPlanNodes } from './explain-parser';

export interface IndexStatsSnapshot {
  tableName: string;
  indexName: string | null;
  keyColumns: string[];
  includedColumns: string[];
  partialPredicate: string | null;
  heapPages: number;
  estimatedRows: number;
  correlation: number;
  nDistinct: number;
  sampleValues: string[];
  availableIndexes: string[];
}

export function buildBTreeVisualization(
  rootPlan: ExplainPlanNodeDto,
  stats: IndexStatsSnapshot,
  sql: string
): BTreeVisualizationDto {
  const all = flattenPlanNodes(rootPlan);
  const scanNode =
    all.find(
      (n) =>
        n.relationName?.toLowerCase() === stats.tableName.toLowerCase() &&
        ['Index Only Scan', 'Index Scan', 'Bitmap Index Scan'].includes(n.nodeType)
    ) ??
    all.find((n) => n.relationName?.toLowerCase() === stats.tableName.toLowerCase()) ??
    all.find((n) => ['Index Only Scan', 'Index Scan', 'Seq Scan', 'Bitmap Heap Scan'].includes(n.nodeType)) ??
    rootPlan;

  const hasIndex = Boolean(stats.indexName);
  const childIndexNode = scanNode?.children?.find((c) => Boolean(c.indexName));
  const indexUsed = scanNode?.indexName ?? childIndexNode?.indexName ?? null;
  const sameIndex = Boolean(indexUsed && stats.indexName && indexUsed.toLowerCase() === stats.indexName.toLowerCase());
  const nodeType = scanNode?.nodeType ?? '';

  let accessMode = 'INDEX_BYPASSED';
  let reason = `Índice ${stats.indexName ?? ''} en catálogo, sin recorrido B+Tree activo.`;

  if (!hasIndex) {
    accessMode = 'NO_INDEX';
    reason = `La tabla ${stats.tableName} no tiene un índice B-Tree seleccionado para esta consulta.`;
  } else if (nodeType === 'Index Only Scan' && sameIndex) {
    accessMode = 'INDEX_ONLY_SCAN';
    reason = `Index Only Scan sobre ${stats.indexName}: todas las columnas requeridas están en el índice (Visibility Map evita saltos al Heap).`;
  } else if ((nodeType === 'Index Scan' || nodeType === 'Bitmap Index Scan') && sameIndex) {
    const cond = scanNode.indexCond ?? sql;
    if (/(>=|<=|<>|>|<|BETWEEN)/i.test(cond)) {
      accessMode = 'INDEX_SCAN_RANGE';
      reason = `Index Scan por rango sobre ${stats.indexName}: desciende del Root al primer Leaf y recorre hojas contiguas (↔).`;
    } else {
      accessMode = 'INDEX_SCAN_EQ';
      reason = `Index Scan por igualdad sobre ${stats.indexName}: búsqueda O(log N) directa al Leaf y fetch puntual por TID.`;
    }
  } else if (nodeType === 'Bitmap Heap Scan' && sameIndex) {
    const missingLeadCol =
      stats.keyColumns.length > 0 && !sql.toLowerCase().includes(stats.keyColumns[0].toLowerCase());
    if (missingLeadCol) {
      accessMode = 'INDEX_BYPASSED';
      reason = `Prefijo izquierdo perdido en ${stats.indexName} (${stats.keyColumns.join(', ')}): PostgreSQL recorre páginas de hojas vía Bitmap Index Scan + reordenamiento en Heap.`;
    } else {
      accessMode = 'INDEX_SCAN_RANGE';
      reason = `Bitmap Scan sobre ${stats.indexName}: combina hojas coincidentes antes de visitar el Heap.`;
    }
  } else if (nodeType === 'Seq Scan') {
    reason = /(\b(EXTRACT|DATE_TRUNC|LOWER|UPPER|TRIM|COALESCE)\s*\(|\b[a-z_][a-z0-9_]*\s*[+\-*/]\s*\d+(?:\.\d+)?\s*=)/i.test(sql)
      ? `El índice ${stats.indexName} fue ignorado (Seq Scan) por una transformación no-SARGable sobre columna indexada.`
      : `PostgreSQL optó por Seq Scan ignorando ${stats.indexName} (prefijo izquierdo ausente o menor costo estimado).`;
  } else if (indexUsed && !sameIndex) {
    reason = `El planificador eligió ${indexUsed} en lugar de ${stats.indexName}.`;
  }

  const vals = resolveSampleKeys(stats.sampleValues);
  const leafPairs = [
    [vals[0], vals[1]],
    [vals[2], vals[3]],
    [vals[4], vals[5]],
    [vals[6], vals[7]],
    [vals[8], vals[9]],
    [vals[10], vals[11]],
  ];

  const highlightActive = accessMode !== 'NO_INDEX' && accessMode !== 'INDEX_BYPASSED';
  const isRange = accessMode === 'INDEX_SCAN_RANGE';
  const activeBranch = pickActiveBranch(sql, isRange);

  const b1Hi = highlightActive && (activeBranch === 1 || isRange);
  const b2Hi = highlightActive && (activeBranch === 2 || isRange);
  const b3Hi = highlightActive && activeBranch === 3;

  const l1Hi = b1Hi;
  const l2Hi = b1Hi || (isRange && highlightActive);
  const l3Hi = b2Hi;
  const l4Hi = b2Hi && isRange;
  const l5Hi = b3Hi;
  const l6Hi = b3Hi && isRange;

  const leafBadge =
    accessMode === 'INDEX_ONLY_SCAN'
      ? 'All-Visible VM (0 Heap)'
      : accessMode.startsWith('INDEX_SCAN')
      ? 'TID -> Heap Fetch'
      : accessMode === 'INDEX_BYPASSED'
      ? 'Ignorado por Planner'
      : 'Sin B+Tree activo';

  const nodes: BTreeNodeDto[] = [
    { id: 'root', level: 0, keys: [leafPairs[2][0], leafPairs[4][0]], highlighted: highlightActive, badge: 'Root (Pág. 0)' },
    { id: 'b1', level: 1, keys: [leafPairs[1][0]], highlighted: b1Hi, badge: null },
    { id: 'b2', level: 1, keys: [leafPairs[3][0]], highlighted: b2Hi, badge: null },
    { id: 'b3', level: 1, keys: [leafPairs[5][0]], highlighted: b3Hi, badge: null },
    { id: 'l1', level: 2, keys: leafPairs[0], highlighted: l1Hi, badge: l1Hi ? leafBadge : null },
    { id: 'l2', level: 2, keys: leafPairs[1], highlighted: l2Hi, badge: l2Hi ? leafBadge : null },
    { id: 'l3', level: 2, keys: leafPairs[2], highlighted: l3Hi, badge: l3Hi ? leafBadge : null },
    { id: 'l4', level: 2, keys: leafPairs[3], highlighted: l4Hi, badge: l4Hi ? leafBadge : null },
    { id: 'l5', level: 2, keys: leafPairs[4], highlighted: l5Hi, badge: l5Hi ? leafBadge : null },
    { id: 'l6', level: 2, keys: leafPairs[5], highlighted: l6Hi, badge: l6Hi ? leafBadge : null },
  ];

  const edges: BTreeEdgeDto[] = [
    { fromId: 'root', toId: 'b1', highlighted: b1Hi, horizontal: false },
    { fromId: 'root', toId: 'b2', highlighted: b2Hi, horizontal: false },
    { fromId: 'root', toId: 'b3', highlighted: b3Hi, horizontal: false },
    { fromId: 'b1', toId: 'l1', highlighted: l1Hi, horizontal: false },
    { fromId: 'b1', toId: 'l2', highlighted: l2Hi, horizontal: false },
    { fromId: 'b2', toId: 'l3', highlighted: l3Hi, horizontal: false },
    { fromId: 'b2', toId: 'l4', highlighted: l4Hi, horizontal: false },
    { fromId: 'b3', toId: 'l5', highlighted: l5Hi, horizontal: false },
    { fromId: 'b3', toId: 'l6', highlighted: l6Hi, horizontal: false },
    { fromId: 'l1', toId: 'l2', highlighted: isRange && l1Hi && l2Hi, horizontal: true },
    { fromId: 'l2', toId: 'l3', highlighted: isRange && l2Hi && l3Hi, horizontal: true },
    { fromId: 'l3', toId: 'l4', highlighted: isRange && l3Hi && l4Hi, horizontal: true },
    { fromId: 'l4', toId: 'l5', highlighted: false, horizontal: true },
    { fromId: 'l5', toId: 'l6', highlighted: false, horizontal: true },
  ];

  const treeHeight = Math.max(2, Math.min(4, Math.ceil(Math.log(Math.max(100, stats.estimatedRows)) / Math.log(100))));

  return {
    tableName: stats.tableName,
    indexName: stats.indexName,
    keyColumns: stats.keyColumns,
    includedColumns: stats.includedColumns,
    partialPredicate: stats.partialPredicate,
    accessMode,
    reason,
    heapPages: stats.heapPages,
    estimatedRows: stats.estimatedRows,
    treeHeight,
    correlation: round3(stats.correlation),
    nDistinct: round2(stats.nDistinct),
    nodes,
    edges,
    availableIndexes: stats.availableIndexes,
    inspectionSource: 'PG_STATS',
    rootBlock: null,
    totalIndexPages: null,
  };
}

function resolveSampleKeys(raw: string[]): string[] {
  if (!raw || raw.length === 0) {
    return ['10', '85', '180', '260', '410', '590', '760', '980', '1240', '1510', '1780', '1990'];
  }
  const out: string[] = [];
  for (let i = 0; i < 12; i++) {
    const idx = Math.min(raw.length - 1, Math.max(0, Math.floor((i * (raw.length - 1)) / 11)));
    const val = raw[idx].trim();
    out.push(val.length > 14 ? `${val.slice(0, 13)}…` : val);
  }
  return out;
}

function pickActiveBranch(sql: string, isRange: boolean): number {
  if (isRange) return 1;
  const match = sql.match(/=\s*('[^']+'|\d+(?:\.\d+)?)/);
  if (!match) return 2;
  const token = match[1].toUpperCase();
  const hash = Math.abs(Array.from(token).reduce((a, c) => (a * 31 + c.charCodeAt(0)) | 0, 1));
  return 1 + (hash % 3);
}

function round2(n: number): number {
  return Math.round(n * 100) / 100;
}

function round3(n: number): number {
  return Math.round(n * 1000) / 1000;
}
