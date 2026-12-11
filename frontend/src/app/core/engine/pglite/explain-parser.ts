import { ExplainPlanNodeDto, ExplainSummaryDto } from '../../models/querylandia.models';

export function parseExplainJson(rawJson: unknown): {
  summary: ExplainSummaryDto;
  planTree: ExplainPlanNodeDto;
  rawPlanJson: string;
} {
  const arr = Array.isArray(rawJson) ? rawJson : [rawJson];
  const top = (arr[0] ?? {}) as Record<string, unknown>;
  const rootRaw = (top['Plan'] ?? {}) as Record<string, unknown>;

  let counter = 0;
  let totalRemoved = 0;
  let totalHeapFetches = 0;
  let hasSeqScan = false;
  let hasSort = false;
  let hasIndexOnlyScan = false;

  const parseNode = (raw: Record<string, unknown>): ExplainPlanNodeDto => {
    counter += 1;
    const nodeId = `node-${counter}`;
    const rawChildren = Array.isArray(raw['Plans']) ? (raw['Plans'] as Record<string, unknown>[]) : [];
    const children = rawChildren.map(parseNode);

    const nodeType = String(raw['Node Type'] ?? 'Unknown');
    const relationName = raw['Relation Name'] ? String(raw['Relation Name']) : null;
    const indexName = raw['Index Name'] ? String(raw['Index Name']) : null;
    const alias = raw['Alias'] ? String(raw['Alias']) : null;
    const startupCost = Number(raw['Startup Cost'] ?? 0);
    const totalCost = Number(raw['Total Cost'] ?? 0);
    const planRows = Math.round(Number(raw['Plan Rows'] ?? 0));
    const actualRows = Math.round(Number(raw['Actual Rows'] ?? 0));
    const actualLoops = Math.max(1, Math.round(Number(raw['Actual Loops'] ?? 1)));
    const actualTotalTimeMs = round3(Number(raw['Actual Total Time'] ?? 0) * actualLoops);

    const hit = Math.round(Number(raw['Shared Hit Blocks'] ?? 0));
    const read = Math.round(Number(raw['Shared Read Blocks'] ?? 0));
    const heapFetches = Math.round(Number(raw['Heap Fetches'] ?? 0));
    const rowsRemoved = Math.round(Number(raw['Rows Removed by Filter'] ?? 0));

    const childTotalTime = children.reduce((acc, c) => acc + c.actualTotalTimeMs, 0);
    const childTotalBlocks = children.reduce((acc, c) => acc + c.sharedHitBlocks + c.sharedReadBlocks, 0);
    const exclusiveTimeMs = round3(Math.max(0, actualTotalTimeMs - childTotalTime));
    const exclusiveSharedBlocks = Math.max(0, hit + read - childTotalBlocks);

    totalRemoved += rowsRemoved;
    totalHeapFetches += heapFetches;
    if (nodeType === 'Seq Scan') hasSeqScan = true;
    if (nodeType === 'Sort') hasSort = true;
    if (nodeType === 'Index Only Scan') hasIndexOnlyScan = true;

    const badges: string[] = [];
    if (nodeType === 'Seq Scan' && (exclusiveSharedBlocks >= 50 || rowsRemoved >= 500)) {
      badges.push('Seq Scan');
    }
    if (nodeType === 'Index Only Scan') badges.push('Index Only');
    if (rowsRemoved >= 500) badges.push('Rows Removed');
    if (heapFetches > 0 && nodeType === 'Index Only Scan') badges.push('Heap Fetches');
    if (planRows > 0 && (actualRows / planRows >= 5 || planRows / Math.max(1, actualRows) >= 5)) {
      badges.push('Bad Estimate');
    }

    const sortKeyRaw = raw['Sort Key'];
    const sortKey = Array.isArray(sortKeyRaw) ? sortKeyRaw.map(String) : [];

    return {
      id: nodeId,
      nodeType,
      relationName,
      indexName,
      alias,
      startupCost,
      totalCost,
      planRows,
      actualRows,
      actualLoops,
      actualTotalTimeMs,
      exclusiveTimeMs,
      sharedHitBlocks: hit,
      sharedReadBlocks: read,
      exclusiveSharedBlocks,
      heapFetches,
      rowsRemovedByFilter: rowsRemoved,
      indexCond: raw['Index Cond'] ? String(raw['Index Cond']) : null,
      filter: raw['Filter'] ? String(raw['Filter']) : null,
      joinFilter: raw['Join Filter'] ? String(raw['Join Filter']) : null,
      sortKey,
      sortSpaceType: raw['Sort Space Type'] ? String(raw['Sort Space Type']) : null,
      badges,
      children,
    };
  };

  const planTree = parseNode(rootRaw);
  const totalHit = planTree.sharedHitBlocks;
  const totalRead = planTree.sharedReadBlocks;
  const planningTimeMs = round3(Number(top['Planning Time'] ?? 0));
  const executionTimeMs = round3(Number(top['Execution Time'] ?? planTree.actualTotalTimeMs));

  return {
    summary: {
      planningTimeMs,
      executionTimeMs,
      totalSharedHitBlocks: totalHit,
      totalSharedReadBlocks: totalRead,
      totalSharedBlocks: totalHit + totalRead,
      totalRowsRemovedByFilter: totalRemoved,
      totalHeapFetches,
      rootNodeType: planTree.nodeType,
      hasSeqScan,
      hasSort,
      hasIndexOnlyScan,
    },
    planTree,
    rawPlanJson: JSON.stringify(arr, null, 2),
  };
}

export function flattenPlanNodes(root: ExplainPlanNodeDto): ExplainPlanNodeDto[] {
  const list: ExplainPlanNodeDto[] = [];
  const visit = (n: ExplainPlanNodeDto) => {
    list.push(n);
    for (const c of n.children) visit(c);
  };
  visit(root);
  return list;
}

function round3(n: number): number {
  return Math.round(n * 1000) / 1000;
}
