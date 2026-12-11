import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { CHALLENGES_CATALOG } from '../../core/engine/pglite';
import { BACKEND_ENGINE, PGLITE_ENGINE, QueryEnginePort } from '../../core/engine/query-engine.port';
import { WorkspaceStore } from '../../core/state/workspace.store';
import { IndexBuilderModalComponent } from './index-builder-modal.component';

function stubEngine(): QueryEnginePort {
  return {
    mode: 'pglite',
    checkHealth: vi.fn().mockResolvedValue({
      postgresAvailable: true,
      postgresMessage: 'OK',
      ollamaAvailable: false,
      ollamaModel: 'test',
    }),
    getChallenges: vi.fn().mockResolvedValue(CHALLENGES_CATALOG),
    getSchema: vi.fn().mockResolvedValue([]),
    listIndexes: vi.fn().mockResolvedValue([]),
    explain: vi.fn(),
    compare: vi.fn(),
    inspectBTree: vi.fn(),
    createIndex: vi.fn(),
    dropIndex: vi.fn(),
    resetIndexes: vi.fn(),
    maintainTable: vi.fn(),
    askAiCoach: vi.fn(),
    getConnectionStatus: vi.fn().mockResolvedValue({
      external: false,
      host: 'localhost',
      port: 5432,
      database: 'querylandia',
      schema: 'ql_sandbox',
      tableCount: 5,
      message: 'Sandbox',
    }),
    connectExternal: vi.fn(),
    disconnectExternal: vi.fn(),
  };
}

describe('IndexBuilderModalComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [IndexBuilderModalComponent],
      providers: [
        { provide: BACKEND_ENGINE, useValue: stubEngine() },
        { provide: PGLITE_ENGINE, useValue: stubEngine() },
      ],
    }).compileComponents();
  });

  it('arma vista previa DDL con DESC, INCLUDE y filtro parcial WHERE y envía la petición', async () => {
    const store = TestBed.inject(WorkspaceStore);
    const applySpy = vi.spyOn(store, 'applySuggestedIndexAndMeasure').mockResolvedValue();
    store.toggleIndexBuilder(true);

    const fixture = TestBed.createComponent(IndexBuilderModalComponent);
    const cmp = fixture.componentInstance;

    cmp.pendingColumnToAdd.set('created_at');
    cmp.addKeyColumn();
    cmp.toggleKeyDirection(1);
    cmp.toggleIncludeColumn('status');
    cmp.partialColumn.set('status');
    cmp.partialValue.set('PENDING');
    fixture.detectChanges();

    expect(cmp.ddlPreview()).toContain('USING btree (customer_id, created_at DESC)');
    expect(cmp.ddlPreview()).toContain('INCLUDE (status)');
    expect(cmp.ddlPreview()).toContain("WHERE status = 'PENDING'");

    await cmp.submit();
    expect(applySpy).toHaveBeenCalledWith({
      table: 'orders',
      keyColumns: ['customer_id', 'created_at:desc'],
      includeColumns: ['status'],
      partialColumn: 'status',
      partialValue: 'PENDING',
      method: 'BTREE',
    });
    expect(store.indexBuilderOpen()).toBe(false);

    cmp.onTableChange({ target: { value: 'polizas' } } as unknown as Event);
    expect(cmp.table()).toBe('polizas');
    expect(cmp.availableColumns()).toContain('fecha_emision');
  });
});
