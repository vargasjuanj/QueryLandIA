export { CHALLENGES_CATALOG } from './challenges.catalog';
export { buildCreateIndexDdl, validateReadOnlySelectSql } from './sql-guard';
export { flattenPlanNodes, parseExplainJson } from './explain-parser';
export { evaluateDiagnostics } from './diagnostic-rules';
export { comparePlans } from './plan-diff';
export { buildBTreeVisualization, type IndexStatsSnapshot } from './btree-builder';
export { buildDeterministicAiAdvice } from './deterministic-coach';
