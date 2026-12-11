import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import {
  AiCoachRequest,
  AiCoachResponseDto,
  BTreeVisualizationDto,
  ChallengeDto,
  ColumnSchemaDto,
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
  PlanComparisonDto,
  TableSchemaDto,
} from '../models/querylandia.models';
import { QueryEnginePort } from './query-engine.port';

interface BackendCompareResponseWire {
  candidateAnalysis?: ExplainResponseDto;
  candidate?: ExplainResponseDto;
  comparison: PlanComparisonDto;
}

interface BackendIndexInfoWire {
  indexName: string;
  tableName: string;
  indexDefinition?: string;
  definition?: string;
  experimentIndex: boolean;
  sizeBytes?: number;
}

interface BackendCreateIndexResponseWire {
  indexName: string;
  tableName: string;
  ddlStatement?: string;
  message?: string;
}

interface BackendTableSchemaWire {
  schemaName: string;
  tableName: string;
  estimatedRows: number;
  heapPages: number;
  columns: ColumnSchemaDto[];
  indexes: BackendIndexInfoWire[];
  tableSizeBytes?: number;
}

@Injectable({ providedIn: 'root' })
export class BackendHttpEngine implements QueryEnginePort {
  private readonly http = inject(HttpClient);
  readonly mode: EngineMode = 'backend';

  explain(sql: string): Promise<ExplainResponseDto> {
    return this.unwrap(firstValueFrom(this.http.post<ExplainResponseDto>('/api/v1/explain', { sql })));
  }

  async compare(baseline: ExplainSummaryDto, candidateSql: string): Promise<CompareResponseDto> {
    const raw = await this.unwrap(
      firstValueFrom(
        this.http.post<BackendCompareResponseWire>('/api/v1/compare', { baseline, candidateSql })
      )
    );
    const candidate = raw.candidateAnalysis ?? raw.candidate;
    if (!candidate) {
      throw new Error('Respuesta inválida de /api/v1/compare: falta candidateAnalysis.');
    }
    return { candidate, comparison: raw.comparison };
  }

  inspectBTree(
    sql: string,
    tableName?: string | null,
    preferredIndexName?: string | null
  ): Promise<BTreeVisualizationDto> {
    return this.unwrap(
      firstValueFrom(
        this.http.post<BTreeVisualizationDto>('/api/v1/btree/inspect', {
          sql,
          tableName: tableName ?? null,
          preferredIndexName: preferredIndexName ?? null,
        })
      )
    );
  }

  async createIndex(request: CreateIndexRequest): Promise<CreateIndexResponseDto> {
    const raw = await this.unwrap(
      firstValueFrom(
        this.http.post<BackendCreateIndexResponseWire>('/api/v1/sandbox/indexes', request)
      )
    );
    return {
      indexName: raw.indexName,
      tableName: raw.tableName,
      ddlStatement: raw.ddlStatement ?? raw.message ?? '',
    };
  }

  dropIndex(indexName: string): Promise<void> {
    return this.unwrap(
      firstValueFrom(this.http.delete<void>(`/api/v1/sandbox/indexes/${encodeURIComponent(indexName)}`))
    );
  }

  async resetIndexes(): Promise<number> {
    const res = await this.unwrap(
      firstValueFrom(this.http.post<{ droppedIndexes: number }>('/api/v1/sandbox/reset', {}))
    );
    return res.droppedIndexes;
  }

  maintainTable(request: MaintainTableRequest): Promise<MaintainTableResponseDto> {
    return this.unwrap(
      firstValueFrom(this.http.post<MaintainTableResponseDto>('/api/v1/sandbox/maintain', request))
    );
  }

  async listIndexes(): Promise<IndexInfoDto[]> {
    const raw = await this.unwrap(
      firstValueFrom(this.http.get<BackendIndexInfoWire[]>('/api/v1/sandbox/indexes'))
    );
    return raw.map((item) => this.normalizeIndex(item));
  }

  async getSchema(): Promise<TableSchemaDto[]> {
    const raw = await this.unwrap(
      firstValueFrom(this.http.get<BackendTableSchemaWire[]>('/api/v1/schema'))
    );
    return raw.map((table) => ({
      ...table,
      indexes: (table.indexes ?? []).map((idx) => this.normalizeIndex(idx)),
    }));
  }

  private normalizeIndex(raw: BackendIndexInfoWire): IndexInfoDto {
    return {
      indexName: raw.indexName,
      tableName: raw.tableName,
      indexDefinition: raw.indexDefinition ?? raw.definition ?? '',
      experimentIndex: raw.experimentIndex,
      sizeBytes: raw.sizeBytes ?? 0,
    };
  }

  getChallenges(): Promise<ChallengeDto[]> {
    return this.unwrap(firstValueFrom(this.http.get<ChallengeDto[]>('/api/v1/challenges')));
  }

  askAiCoach(request: AiCoachRequest): Promise<AiCoachResponseDto> {
    return this.unwrap(firstValueFrom(this.http.post<AiCoachResponseDto>('/api/v1/ai/coach', request)));
  }

  checkHealth(): Promise<DepsHealthDto> {
    return firstValueFrom(this.http.get<DepsHealthDto>('/api/v1/health/deps'));
  }

  getConnectionStatus(): Promise<ConnectionStatusDto> {
    return this.unwrap(firstValueFrom(this.http.get<ConnectionStatusDto>('/api/v1/connection/status')));
  }

  connectExternal(request: ExternalConnectionRequest): Promise<ConnectionStatusDto> {
    return this.unwrap(
      firstValueFrom(this.http.post<ConnectionStatusDto>('/api/v1/connection/connect', request))
    );
  }

  disconnectExternal(): Promise<ConnectionStatusDto> {
    return this.unwrap(firstValueFrom(this.http.post<ConnectionStatusDto>('/api/v1/connection/disconnect', {})));
  }

  private async unwrap<T>(promise: Promise<T>): Promise<T> {
    try {
      return await promise;
    } catch (err) {
      if (err instanceof HttpErrorResponse) {
        const detail =
          (err.error && typeof err.error === 'object' && (err.error.detail || err.error.message)) ||
          err.message;
        throw new Error(String(detail));
      }
      throw err;
    }
  }
}
