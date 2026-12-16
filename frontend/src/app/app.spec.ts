import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { App } from './app';
import { CHALLENGES_CATALOG } from './core/engine/pglite';
import { BACKEND_ENGINE, PGLITE_ENGINE, QueryEnginePort } from './core/engine/query-engine.port';
import { WorkspaceStore } from './core/state/workspace.store';

function createMockEngine(available: boolean): QueryEnginePort {
  return {
    mode: available ? 'backend' : 'pglite',
    checkHealth: vi.fn().mockResolvedValue({
      postgresAvailable: available,
      postgresMessage: available ? 'OK' : 'WASM ready',
      ollamaAvailable: false,
      ollamaModel: 'qwen2.5-coder:3b',
    }),
    getChallenges: vi.fn().mockResolvedValue(CHALLENGES_CATALOG),
    getSchema: vi.fn().mockResolvedValue([]),
    listIndexes: vi.fn().mockResolvedValue([]),
    explain: vi.fn().mockResolvedValue({
      sql: CHALLENGES_CATALOG[1].initialSql,
      summary: {
        planningTimeMs: 0.2,
        executionTimeMs: 8.5,
        totalSharedHitBlocks: 320,
        totalSharedReadBlocks: 0,
        totalSharedBlocks: 320,
        totalRowsRemovedByFilter: 19975,
        totalHeapFetches: 0,
        rootNodeType: 'Sort',
        hasSeqScan: true,
        hasSort: true,
        hasIndexOnlyScan: false,
      },
      planTree: {
        id: 'node-1',
        nodeType: 'Seq Scan',
        relationName: 'orders',
        startupCost: 0,
        totalCost: 300,
        planRows: 25,
        actualRows: 25,
        actualLoops: 1,
        actualTotalTimeMs: 8.5,
        exclusiveTimeMs: 8.5,
        sharedHitBlocks: 320,
        sharedReadBlocks: 0,
        exclusiveSharedBlocks: 320,
        heapFetches: 0,
        rowsRemovedByFilter: 19975,
        filter: '(customer_id = 421)',
        sortKey: [],
        badges: ['Seq Scan'],
        children: [],
      },
      rawPlanJson: '[]',
      grid: { columns: ['id'], rows: [{ id: 1 }], returnedRows: 1, truncated: false },
      diagnostics: [
        {
          ruleCode: 'PG-R02',
          severity: 'HIGH',
          title: 'Full Seq Scan en tabla orders',
          evidence: '320 bloques leídos.',
          explanation: 'Prefijo invertido en índice.',
          suggestedAction: 'Crear índice (customer_id, created_at DESC).',
          suggestedIndex: {
            table: 'orders',
            keyColumns: ['customer_id', 'created_at:desc'],
            includeColumns: [],
            partialColumn: null,
            partialValue: null,
            method: 'BTREE',
          },
          suggestedSql: null,
        },
      ],
      btreeVisualization: {
        tableName: 'orders',
        indexName: 'idx_orders_region_customer',
        keyColumns: ['region', 'customer_id'],
        includedColumns: [],
        partialPredicate: null,
        accessMode: 'INDEX_BYPASSED',
        reason: 'Ignorado por prefijo invertido',
        heapPages: 320,
        estimatedRows: 20000,
        treeHeight: 3,
        correlation: 0.01,
        nDistinct: 2000,
        nodes: [],
        edges: [],
        availableIndexes: ['idx_orders_region_customer'],
      },
    }),
    compare: vi.fn(),
    inspectBTree: vi.fn(),
    createIndex: vi.fn(),
    dropIndex: vi.fn(),
    resetIndexes: vi.fn(),
    maintainTable: vi.fn(),
    askAiCoach: vi.fn(),
    getConnectionStatus: vi.fn().mockResolvedValue({
      external: false,
      host: available ? 'localhost' : 'browser-wasm',
      port: available ? 5432 : 0,
      database: available ? 'querylandia' : 'pglite',
      schema: 'ql_sandbox',
      tableCount: 5,
      message: 'OK',
    }),
    connectExternal: vi.fn(),
    disconnectExternal: vi.fn(),
  };
}

describe('App Dark-IDE Shell', () => {
  beforeEach(async () => {
    const backendMock = createMockEngine(false);
    const pgliteMock = createMockEngine(true);

    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        { provide: BACKEND_ENGINE, useValue: backendMock },
        { provide: PGLITE_ENGINE, useValue: pgliteMock },
      ],
    }).compileComponents();
  });

  it('renders QueryLand.IA Material 3 header, SQL Libre + 10 challenges, no-spoiler hint, DB2 guide and live panes', async () => {
    const store = TestBed.inject(WorkspaceStore);
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    await vi.waitFor(() => {
      expect(store.initializing()).toBe(false);
    });
    await fixture.whenStable();
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('QueryLand.IA');
    expect(el.textContent).not.toContain('v2');
    expect(el.textContent).not.toContain('Luke');
    expect(el.textContent).toContain('Retos (10)');
    expect(el.textContent).toContain('SQL Libre');
    expect(el.textContent).toContain('10. Seguros Q2: Cuotas Impagas sin Siniestros');
    expect(el.textContent).toContain('Seq Scan');
    expect(el.textContent).toContain('INDEX_BYPASSED');
    expect(el.textContent).toContain('Diagnóstico');
    expect(el.querySelector('[data-icon="diagnostic"]')).not.toBeNull();
    expect(el.querySelector('[data-icon="ai-sparkle"]')).toBeNull();
    expect(el.textContent).toContain('Guía SQL');
    expect(el.textContent).toContain('Ver pista');
    expect(el.textContent).not.toContain('Reto superado');
    expect(el.textContent).not.toContain('Conectar PG');

    store.toggleAiDrawer(true);
    fixture.detectChanges();
    expect(el.textContent).not.toContain('Preguntar');

    await store.selectChallenge('__free__');
    fixture.detectChanges();
    expect(el.textContent).not.toContain('Ver pista');
  });
});
