import { InjectionToken } from '@angular/core';
import {
  AiCoachRequest,
  AiCoachResponseDto,
  BTreeVisualizationDto,
  ChallengeDto,
  CompareResponseDto,
  ConnectionStatusDto,
  CreateIndexRequest,
  CreateIndexResponseDto,
  DepsHealthDto,
  EngineMode,
  ExplainResponseDto,
  ExplainSummaryDto,
  ExternalConnectionRequest,
  IndexInfoDto,
  MaintainTableRequest,
  MaintainTableResponseDto,
  TableSchemaDto,
} from '../models/querylandia.models';

export interface QueryEnginePort {
  readonly mode: EngineMode;
  explain(sql: string): Promise<ExplainResponseDto>;
  compare(baseline: ExplainSummaryDto, candidateSql: string): Promise<CompareResponseDto>;
  inspectBTree(sql: string, tableName?: string | null, preferredIndexName?: string | null): Promise<BTreeVisualizationDto>;
  createIndex(request: CreateIndexRequest): Promise<CreateIndexResponseDto>;
  dropIndex(indexName: string): Promise<void>;
  resetIndexes(): Promise<number>;
  maintainTable(request: MaintainTableRequest): Promise<MaintainTableResponseDto>;
  listIndexes(): Promise<IndexInfoDto[]>;
  getSchema(): Promise<TableSchemaDto[]>;
  getChallenges(): Promise<ChallengeDto[]>;
  askAiCoach(request: AiCoachRequest): Promise<AiCoachResponseDto>;
  checkHealth(): Promise<DepsHealthDto>;
  getConnectionStatus(): Promise<ConnectionStatusDto>;
  connectExternal(request: ExternalConnectionRequest): Promise<ConnectionStatusDto>;
  disconnectExternal(): Promise<ConnectionStatusDto>;
}

export const BACKEND_ENGINE = new InjectionToken<QueryEnginePort>('BACKEND_ENGINE');
export const PGLITE_ENGINE = new InjectionToken<QueryEnginePort>('PGLITE_ENGINE');
