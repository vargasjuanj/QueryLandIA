import { describe, expect, it } from 'vitest';
import {
  buildBTreeVisualization,
  buildCreateIndexDdl,
  buildDeterministicAiAdvice,
  comparePlans,
  evaluateDiagnostics,
  parseExplainJson,
  validateReadOnlySelectSql,
} from './pglite';

describe('pglite-diagnostics pure engine', () => {
  it('blocks unsafe DDL/DML and allows SELECT/WITH', () => {
    expect(() => validateReadOnlySelectSql('DROP TABLE ql_sandbox.invoices')).toThrow();
    expect(() => validateReadOnlySelectSql('SELECT 1; DELETE FROM invoices')).toThrow();
    expect(validateReadOnlySelectSql('SELECT id FROM ql_sandbox.invoices;')).toBe(
      'SELECT id FROM ql_sandbox.invoices'
    );
  });

  it('parses EXPLAIN JSON, infers PG-R02 + PG-R06 generically from schema and builds Bypassed B+Tree', () => {
    const rawExplain = [
      {
        'Planning Time': 0.25,
        'Execution Time': 9.4,
        Plan: {
          'Node Type': 'Sort',
          'Startup Cost': 310,
          'Total Cost': 315,
          'Plan Rows': 25,
          'Actual Rows': 24,
          'Actual Loops': 1,
          'Actual Total Time': 9.2,
          'Shared Hit Blocks': 320,
          'Shared Read Blocks': 0,
          'Sort Key': ['issued_at DESC'],
          'Sort Space Type': 'quicksort',
          Plans: [
            {
              'Node Type': 'Seq Scan',
              'Relation Name': 'invoices',
              Alias: 'invoices',
              'Startup Cost': 0,
              'Total Cost': 300,
              'Plan Rows': 25,
              'Actual Rows': 24,
              'Actual Loops': 1,
              'Actual Total Time': 8.0,
              'Shared Hit Blocks': 320,
              'Shared Read Blocks': 0,
              Filter: '(account_id = 421)',
              'Rows Removed by Filter': 19976,
            },
          ],
        },
      },
    ];

    const sql =
      "SELECT id, state, issued_at, amount FROM public.invoices WHERE account_id = 421 AND issued_at >= '2025-06-01' ORDER BY issued_at DESC;";
    const parsed = parseExplainJson(rawExplain);
    expect(parsed.summary.totalSharedBlocks).toBe(320);
    expect(parsed.summary.hasSeqScan).toBe(true);
    expect(parsed.summary.hasSort).toBe(true);

    const schema = [
      {
        schemaName: 'public',
        tableName: 'invoices',
        estimatedRows: 20000,
        heapPages: 320,
        columns: [
          { name: 'id', dataType: 'bigint', nullable: false },
          { name: 'account_id', dataType: 'integer', nullable: false },
          { name: 'state', dataType: 'varchar', nullable: false },
          { name: 'issued_at', dataType: 'timestamp', nullable: false },
          { name: 'amount', dataType: 'numeric', nullable: false },
        ],
        indexes: [],
      },
    ];

    const findings = evaluateDiagnostics(sql, parsed.planTree, parsed.summary, schema);
    expect(findings.some((f) => f.ruleCode === 'PG-R02')).toBe(true);
    expect(findings.find((f) => f.ruleCode === 'PG-R02')?.suggestedIndex?.keyColumns).toEqual([
      'account_id',
      'issued_at:desc',
    ]);

    const cmp = comparePlans(parsed.summary, {
      ...parsed.summary,
      totalSharedBlocks: 4,
      totalRowsRemovedByFilter: 0,
      executionTimeMs: 0.4,
      rootNodeType: 'Index Scan',
      hasSeqScan: false,
      hasSort: false,
    });
    expect(cmp.verdict).toBe('IMPROVED');
    expect(cmp.sharedBlocksReductionPct).toBeCloseTo(98.8, 1);

    const btree = buildBTreeVisualization(
      parsed.planTree,
      {
        tableName: 'invoices',
        indexName: 'idx_invoices_region_account',
        keyColumns: ['region', 'account_id'],
        includedColumns: [],
        partialPredicate: null,
        heapPages: 320,
        estimatedRows: 20000,
        correlation: 0.02,
        nDistinct: 5,
        sampleValues: ['AR', 'BR', 'CL', 'MX', 'US'],
        availableIndexes: ['idx_invoices_region_account'],
      },
      sql
    );
    expect(btree.accessMode).toBe('INDEX_BYPASSED');
    expect(btree.nodes).toHaveLength(10);
  });

  it('generates distinct DDL slugs for INCLUDE and includes userQuestion in deterministic coach', () => {
    const plain = buildCreateIndexDdl({
      table: 'orders',
      keyColumns: ['customer_id'],
      includeColumns: [],
      method: 'BTREE',
    });
    const covering = buildCreateIndexDdl({
      table: 'orders',
      keyColumns: ['customer_id'],
      includeColumns: ['status', 'total_amount'],
      method: 'BTREE',
    });
    expect(plain.indexName).not.toBe(covering.indexName);
    expect(covering.ddl).toContain('INCLUDE (status, total_amount)');

    const advice = buildDeterministicAiAdvice({
      sql: 'SELECT account_id FROM public.invoices WHERE account_id = 421',
      summary: {
        planningTimeMs: 0.1,
        executionTimeMs: 0.4,
        totalSharedHitBlocks: 5,
        totalSharedReadBlocks: 0,
        totalSharedBlocks: 5,
        totalRowsRemovedByFilter: 0,
        totalHeapFetches: 0,
        rootNodeType: 'Index Only Scan',
        hasSeqScan: false,
        hasSort: false,
        hasIndexOnlyScan: true,
      },
      diagnostics: [],
      schema: [],
      userQuestion: '¿Por qué no visita el Heap?',
    });
    expect(advice.whyItHappened).toContain('¿Por qué no visita el Heap?');
  });

  it('detects deep OFFSET and COUNT(*)=0 anti-join universally with PG-R05', () => {
    const mockPlan = {
      id: 'node-1',
      nodeType: 'Limit',
      startupCost: 500,
      totalCost: 600,
      planRows: 20,
      actualRows: 20,
      actualLoops: 1,
      actualTotalTimeMs: 12,
      exclusiveTimeMs: 12,
      sharedHitBlocks: 950,
      sharedReadBlocks: 0,
      exclusiveSharedBlocks: 950,
      heapFetches: 0,
      rowsRemovedByFilter: 0,
      sortKey: [],
      badges: [],
      children: [],
    };
    const mockSummary = {
      planningTimeMs: 0.2,
      executionTimeMs: 12,
      totalSharedHitBlocks: 950,
      totalSharedReadBlocks: 0,
      totalSharedBlocks: 950,
      totalRowsRemovedByFilter: 0,
      totalHeapFetches: 0,
      rootNodeType: 'Limit',
      hasSeqScan: false,
      hasSort: false,
      hasIndexOnlyScan: false,
    };

    const offsetSql =
      'SELECT id, issued_at FROM public.invoices ORDER BY issued_at DESC, id DESC OFFSET 10000 LIMIT 20;';
    const offsetFindings = evaluateDiagnostics(offsetSql, mockPlan, mockSummary, []);
    const offsetR05 = offsetFindings.find((f) => f.ruleCode === 'PG-R05');
    expect(offsetR05?.suggestedAction).toContain('Keyset');
    expect(offsetR05?.suggestedSql).toBeNull();

    const antiJoinSql =
      'SELECT a.id FROM public.accounts a WHERE (SELECT COUNT(*) FROM public.invoices i WHERE i.account_id = a.id) = 0;';
    const antiFindings = evaluateDiagnostics(antiJoinSql, mockPlan, mockSummary, []);
    const antiR05 = antiFindings.find((f) => f.ruleCode === 'PG-R05');
    expect(antiR05?.suggestedAction).toContain('NOT EXISTS');
    expect(antiR05?.suggestedSql).toBeNull();
  });

  it('detects generic arithmetic /10000=YYYY PG-R01 and prefix redundancy PG-R08', () => {
    const mockPlan = {
      id: 'n1',
      nodeType: 'Seq Scan',
      relationName: 'policies',
      startupCost: 0,
      totalCost: 200,
      planRows: 500,
      actualRows: 450,
      actualLoops: 1,
      actualTotalTimeMs: 4,
      exclusiveTimeMs: 4,
      sharedHitBlocks: 95,
      sharedReadBlocks: 0,
      exclusiveSharedBlocks: 95,
      heapFetches: 0,
      rowsRemovedByFilter: 9000,
      sortKey: [],
      badges: [],
      children: [],
    };
    const mockSummary = {
      planningTimeMs: 0.2,
      executionTimeMs: 4,
      totalSharedHitBlocks: 95,
      totalSharedReadBlocks: 0,
      totalSharedBlocks: 95,
      totalRowsRemovedByFilter: 9000,
      totalHeapFetches: 0,
      rootNodeType: 'Seq Scan',
      hasSeqScan: true,
      hasSort: false,
      hasIndexOnlyScan: false,
    };
    const sql = 'SELECT policy_id FROM public.policies WHERE branch = 1 AND emit_ymd / 10000 = 2026;';
    const schema = [
      {
        schemaName: 'public',
        tableName: 'installments',
        estimatedRows: 6000,
        heapPages: 40,
        columns: [],
        indexes: [
          {
            indexName: 'idx_narrow',
            tableName: 'installments',
            indexDefinition: 'CREATE INDEX idx_narrow ON public.installments USING btree (policy_id)',
            experimentIndex: false,
          },
          {
            indexName: 'idx_wide',
            tableName: 'installments',
            indexDefinition: 'CREATE INDEX idx_wide ON public.installments USING btree (policy_id, paid)',
            experimentIndex: false,
          },
        ],
      },
    ];
    const findings = evaluateDiagnostics(sql, mockPlan, mockSummary, schema);
    expect(findings.find((f) => f.ruleCode === 'PG-R01')?.suggestedAction).toContain('20260101');
    expect(findings.find((f) => f.ruleCode === 'PG-R08')?.evidence).toContain('idx_narrow');

    const cteNoFalsePositive = `WITH ultima AS (
      SELECT o.customer_id FROM public.invoices o WHERE o.state = 'OPEN'
    )
    SELECT a.id, COALESCE(COUNT(u.customer_id), 0)
    FROM public.accounts a
    LEFT JOIN ultima u ON u.customer_id = a.id
    WHERE a.active = true
    GROUP BY a.id;`;
    const cteFindings = evaluateDiagnostics(cteNoFalsePositive, mockPlan, mockSummary, []);
    expect(cteFindings.some((f) => f.ruleCode === 'PG-R01')).toBe(false);
  });
});
