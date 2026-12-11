export type IndexMethod = 'BTREE' | 'HASH' | 'GIN' | 'BRIN';
export type EngineMode = 'pglite' | 'backend';
export type ExplainMetricMode = 'blocks' | 'time' | 'cost' | 'rows';

export interface CreateIndexRequest {
  table: string;
  keyColumns: string[];
  includeColumns?: string[] | null;
  partialColumn?: string | null;
  partialValue?: string | null;
  method?: IndexMethod | null;
}

export interface CreateIndexResponseDto {
  indexName: string;
  tableName: string;
  ddlStatement: string;
}

export interface DiagnosticFindingDto {
  ruleCode: string;
  severity: string;
  title: string;
  evidence: string;
  explanation: string;
  suggestedAction: string;
  suggestedIndex?: CreateIndexRequest | null;
  suggestedSql?: string | null;
}

export interface ExplainPlanNodeDto {
  id: string;
  nodeType: string;
  relationName?: string | null;
  indexName?: string | null;
  alias?: string | null;
  startupCost: number;
  totalCost: number;
  planRows: number;
  actualRows: number;
  actualLoops: number;
  actualTotalTimeMs: number;
  exclusiveTimeMs: number;
  sharedHitBlocks: number;
  sharedReadBlocks: number;
  exclusiveSharedBlocks: number;
  heapFetches: number;
  rowsRemovedByFilter: number;
  indexCond?: string | null;
  filter?: string | null;
  joinFilter?: string | null;
  sortKey: string[];
  sortSpaceType?: string | null;
  badges: string[];
  children: ExplainPlanNodeDto[];
}

export interface ExplainSummaryDto {
  planningTimeMs: number;
  executionTimeMs: number;
  totalSharedHitBlocks: number;
  totalSharedReadBlocks: number;
  totalSharedBlocks: number;
  totalRowsRemovedByFilter: number;
  totalHeapFetches: number;
  rootNodeType: string;
  hasSeqScan: boolean;
  hasSort: boolean;
  hasIndexOnlyScan: boolean;
}

export interface QueryResultGridDto {
  columns: string[];
  rows: Record<string, unknown>[];
  returnedRows: number;
  truncated: boolean;
}

export interface BTreeNodeDto {
  id: string;
  level: number;
  keys: string[];
  highlighted: boolean;
  badge?: string | null;
}

export interface BTreeEdgeDto {
  fromId: string;
  toId: string;
  highlighted: boolean;
  horizontal: boolean;
}

export interface BTreeVisualizationDto {
  tableName: string;
  indexName?: string | null;
  keyColumns: string[];
  includedColumns: string[];
  partialPredicate?: string | null;
  accessMode: string;
  reason: string;
  heapPages: number;
  estimatedRows: number;
  treeHeight: number;
  correlation: number;
  nDistinct: number;
  nodes: BTreeNodeDto[];
  edges: BTreeEdgeDto[];
  availableIndexes: string[];
  inspectionSource?: string;
  rootBlock?: number | null;
  totalIndexPages?: number | null;
}

export interface ExplainResponseDto {
  sql: string;
  summary: ExplainSummaryDto;
  planTree: ExplainPlanNodeDto;
  rawPlanJson: string;
  grid: QueryResultGridDto;
  diagnostics: DiagnosticFindingDto[];
  btreeVisualization?: BTreeVisualizationDto | null;
}

export interface PlanComparisonDto {
  sharedBlocksDelta: number;
  sharedBlocksReductionPct: number;
  rowsRemovedDelta: number;
  executionTimeDeltaMs: number;
  heapFetchesDelta: number;
  operatorTransition: string;
  verdict: string;
  explanation: string;
}

export interface CompareResponseDto {
  candidate: ExplainResponseDto;
  comparison: PlanComparisonDto;
}

export interface ChallengeDto {
  id: string;
  title: string;
  conceptTag: string;
  description: string;
  goal: string;
  hint: string;
  targetMaxBlocks: number;
  initialSql: string;
  expectedOutcome: string;
}

export interface ColumnSchemaDto {
  name: string;
  dataType: string;
  nullable: boolean;
}

export interface IndexInfoDto {
  indexName: string;
  tableName: string;
  indexDefinition: string;
  experimentIndex: boolean;
  sizeBytes?: number;
}

export interface TableSchemaDto {
  schemaName: string;
  tableName: string;
  estimatedRows: number;
  heapPages: number;
  columns: ColumnSchemaDto[];
  indexes: IndexInfoDto[];
  tableSizeBytes?: number;
}

export interface MaintainTableRequest {
  table: string;
  action: 'ANALYZE' | 'CLUSTER';
  indexName?: string | null;
}

export interface MaintainTableResponseDto {
  table: string;
  action: string;
  message: string;
}

export interface AiCoachRequest {
  sql: string;
  summary: ExplainSummaryDto;
  diagnostics: DiagnosticFindingDto[];
  schema: TableSchemaDto[];
  userQuestion?: string | null;
}

export interface AiCoachResponseDto {
  degradedMode: boolean;
  model: string;
  diagnosis: string;
  whyItHappened: string;
  recommendation: string;
  suggestedIndex?: CreateIndexRequest | null;
  suggestedSql?: string | null;
  citedRules: string[];
}

export interface DepsHealthDto {
  postgresAvailable: boolean;
  postgresMessage: string;
  ollamaAvailable: boolean;
  ollamaModel: string;
}

export interface ExternalConnectionRequest {
  host: string;
  port: number;
  database: string;
  schema: string;
  username: string;
  password: string;
  ssl: boolean;
}

export interface ConnectionStatusDto {
  external: boolean;
  host: string;
  port: number;
  database: string;
  schema: string;
  tableCount: number;
  message: string;
}
