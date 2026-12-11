import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BackendHttpEngine } from './backend-http.engine';
import { ExplainSummaryDto } from '../models/querylandia.models';

describe('BackendHttpEngine', () => {
  let engine: BackendHttpEngine;
  let httpMock: HttpTestingController;

  const baseline: ExplainSummaryDto = {
    planningTimeMs: 0.2,
    executionTimeMs: 1.5,
    totalSharedHitBlocks: 100,
    totalSharedReadBlocks: 0,
    totalSharedBlocks: 100,
    totalRowsRemovedByFilter: 22,
    totalHeapFetches: 0,
    rootNodeType: 'Sort',
    hasSeqScan: false,
    hasSort: true,
    hasIndexOnlyScan: false,
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), BackendHttpEngine],
    });
    engine = TestBed.inject(BackendHttpEngine);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('mapea candidateAnalysis del backend Java a candidate manteniendo btreeVisualization', async () => {
    const promise = engine.compare(baseline, 'SELECT id FROM ql_sandbox.orders');

    const req = httpMock.expectOne('/api/v1/compare');
    expect(req.request.method).toBe('POST');
    req.flush({
      candidateAnalysis: {
        sql: 'SELECT id FROM ql_sandbox.orders',
        summary: { ...baseline, totalSharedHitBlocks: 7, totalSharedBlocks: 7, hasSort: false },
        planTree: {
          id: 'node-1',
          nodeType: 'Index Scan',
          relationName: 'orders',
          indexName: 'idx_ql_exp_test',
          startupCost: 0.29,
          totalCost: 8.4,
          planRows: 5,
          actualRows: 5,
          actualLoops: 1,
          actualTotalTimeMs: 0.08,
          exclusiveTimeMs: 0.08,
          sharedHitBlocks: 7,
          sharedReadBlocks: 0,
          exclusiveSharedBlocks: 7,
          heapFetches: 0,
          rowsRemovedByFilter: 0,
          sortKey: [],
          badges: ['Index Scan'],
          children: [],
        },
        rawPlanJson: '[]',
        grid: { columns: ['id'], rows: [{ id: 1 }], returnedRows: 1, truncated: false },
        diagnostics: [],
        btreeVisualization: {
          tableName: 'orders',
          indexName: 'idx_ql_exp_test',
          keyColumns: ['customer_id', 'created_at'],
          includedColumns: [],
          partialPredicate: null,
          accessMode: 'INDEX_SEEK',
          reason: 'B+Tree seek activo',
          heapPages: 911,
          estimatedRows: 50000,
          treeHeight: 3,
          correlation: 0.99,
          nDistinct: 2000,
          nodes: [],
          edges: [],
          availableIndexes: ['idx_ql_exp_test'],
        },
      },
      comparison: {
        sharedBlocksDelta: -93,
        sharedBlocksReductionPct: 93.0,
        rowsRemovedDelta: -22,
        executionTimeDeltaMs: -1.42,
        heapFetchesDelta: 0,
        operatorTransition: 'Sort -> Index Scan',
        verdict: 'IMPROVED',
        explanation: 'Reducción de 100 a 7 bloques',
      },
    });

    const result = await promise;
    expect(result.candidate.summary.totalSharedBlocks).toBe(7);
    expect(result.candidate.btreeVisualization?.indexName).toBe('idx_ql_exp_test');
    expect(result.comparison.verdict).toBe('IMPROVED');
  });

  it('normaliza definition de Java a indexDefinition en listIndexes y getSchema', async () => {
    const indexesPromise = engine.listIndexes();
    const indexesReq = httpMock.expectOne('/api/v1/sandbox/indexes');
    indexesReq.flush([
      {
        indexName: 'idx_ql_exp_abc',
        tableName: 'orders',
        definition: 'CREATE INDEX idx_ql_exp_abc ON ql_sandbox.orders (customer_id)',
        experimentIndex: true,
      },
    ]);
    const indexes = await indexesPromise;
    expect(indexes[0].indexDefinition).toBe(
      'CREATE INDEX idx_ql_exp_abc ON ql_sandbox.orders (customer_id)'
    );

    const schemaPromise = engine.getSchema();
    const schemaReq = httpMock.expectOne('/api/v1/schema');
    schemaReq.flush([
      {
        schemaName: 'ql_sandbox',
        tableName: 'orders',
        estimatedRows: 50000,
        heapPages: 911,
        columns: [{ name: 'id', dataType: 'bigint', nullable: false }],
        indexes: [
          {
            indexName: 'orders_pkey',
            tableName: 'orders',
            definition: 'CREATE UNIQUE INDEX orders_pkey ON ql_sandbox.orders (id)',
            experimentIndex: false,
          },
        ],
      },
    ]);
    const schema = await schemaPromise;
    expect(schema[0].indexes[0].indexDefinition).toBe(
      'CREATE UNIQUE INDEX orders_pkey ON ql_sandbox.orders (id)'
    );
  });

  it('mapea message del backend Java a ddlStatement en createIndex', async () => {
    const promise = engine.createIndex({
      table: 'orders',
      keyColumns: ['customer_id', 'created_at'],
    });

    const req = httpMock.expectOne('/api/v1/sandbox/indexes');
    req.flush({
      indexName: 'idx_ql_exp_123',
      tableName: 'orders',
      message: 'Índice idx_ql_exp_123 creado en ql_sandbox.orders',
    });

    const res = await promise;
    expect(res.indexName).toBe('idx_ql_exp_123');
    expect(res.ddlStatement).toBe('Índice idx_ql_exp_123 creado en ql_sandbox.orders');
  });

  it('envía POST /api/v1/sandbox/maintain en maintainTable', async () => {
    const promise = engine.maintainTable({ table: 'polizas', action: 'ANALYZE' });

    const req = httpMock.expectOne('/api/v1/sandbox/maintain');
    expect(req.request.method).toBe('POST');
    req.flush({ table: 'polizas', action: 'ANALYZE', message: 'ANALYZE completado' });

    const res = await promise;
    expect(res.action).toBe('ANALYZE');
    expect(res.message).toBe('ANALYZE completado');
  });
});
