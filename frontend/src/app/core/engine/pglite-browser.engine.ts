import { Injectable } from '@angular/core';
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
  ExplainPlanNodeDto,
  ExplainResponseDto,
  ExplainSummaryDto,
  ExternalConnectionRequest,
  IndexInfoDto,
  MaintainTableRequest,
  MaintainTableResponseDto,
  QueryResultGridDto,
  TableSchemaDto,
} from '../models/querylandia.models';
import {
  buildBTreeVisualization,
  buildCreateIndexDdl,
  buildDeterministicAiAdvice,
  CHALLENGES_CATALOG,
  comparePlans,
  evaluateDiagnostics,
  IndexStatsSnapshot,
  parseExplainJson,
  validateReadOnlySelectSql,
} from './pglite';
import { QueryEnginePort } from './query-engine.port';

@Injectable({ providedIn: 'root' })
export class PGliteBrowserEngine implements QueryEnginePort {
  readonly mode: EngineMode = 'pglite';
  private dbPromise: Promise<any> | null = null;

  private async getDb(): Promise<any> {
    if (!this.dbPromise) {
      this.dbPromise = this.initDatabase().catch((err) => {
        this.dbPromise = null;
        throw err;
      });
    }
    return this.dbPromise;
  }

  private async initDatabase(): Promise<any> {
    const resolveAsset = (file: string): string =>
      typeof document !== 'undefined' && document.baseURI
        ? new URL(`assets/pglite/${file}`, document.baseURI).toString()
        : `assets/pglite/${file}`;

    const [{ PGlite }, wasmModule, initdbWasmModule, fsBundle] = await Promise.all([
      import('@electric-sql/pglite'),
      WebAssembly.compileStreaming(fetch(resolveAsset('pglite.wasm'))).catch(() => undefined),
      WebAssembly.compileStreaming(fetch(resolveAsset('initdb.wasm'))).catch(() => undefined),
      fetch(resolveAsset('pglite.data'))
        .then((r) => (r.ok ? r.blob() : undefined))
        .catch(() => undefined),
    ]);

    const opts: Record<string, unknown> = {};
    if (wasmModule) opts['pgliteWasmModule'] = wasmModule;
    if (initdbWasmModule) opts['initdbWasmModule'] = initdbWasmModule;
    if (fsBundle) opts['fsBundle'] = fsBundle;

    const db = await PGlite.create(opts);
    await db.exec(`
      CREATE SCHEMA IF NOT EXISTS ql_sandbox;

      CREATE TABLE IF NOT EXISTS ql_sandbox.customers (
        id INT PRIMARY KEY,
        full_name VARCHAR(120) NOT NULL,
        tier VARCHAR(20) NOT NULL,
        created_at TIMESTAMP NOT NULL
      );

      CREATE TABLE IF NOT EXISTS ql_sandbox.orders (
        id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
        customer_id INT NOT NULL,
        status VARCHAR(20) NOT NULL,
        region VARCHAR(20) NOT NULL,
        created_at TIMESTAMP NOT NULL,
        total_amount NUMERIC(10, 2) NOT NULL,
        notes TEXT NOT NULL
      );

      SELECT setseed(0.42);

      INSERT INTO ql_sandbox.customers (id, full_name, tier, created_at)
      SELECT g,
             'Cliente ' || lpad(g::text, 4, '0'),
             CASE WHEN g % 10 = 0 THEN 'VIP' ELSE 'STANDARD' END,
             TIMESTAMP '2022-01-01 00:00:00' + ((g % 1000) * INTERVAL '1 day')
      FROM generate_series(1, 2000) AS g
      ON CONFLICT DO NOTHING;

      INSERT INTO ql_sandbox.orders (customer_id, status, region, created_at, total_amount, notes)
      SELECT 1 + floor(random() * 2000)::int,
             CASE
               WHEN r < 0.88 THEN 'PAID'
               WHEN r < 0.96 THEN 'SHIPPED'
               WHEN r < 0.99 THEN 'CANCELLED'
               ELSE 'PENDING'
             END,
             (ARRAY['AR', 'BR', 'CL', 'MX', 'US'])[1 + floor(random() * 5)::int],
             TIMESTAMP '2023-01-01 00:00:00' + (random() * INTERVAL '1095 days'),
             round((15 + random() * 985)::numeric, 2),
             'Pedido sandbox ' || lpad(gs::text, 6, '0') || ' - payload real ~60B para medir bloques 8KB'
      FROM (
        SELECT gs, random() AS r
        FROM generate_series(1, 20000) AS gs
      ) AS src;

      CREATE INDEX IF NOT EXISTS idx_orders_created_at ON ql_sandbox.orders (created_at);
      CREATE INDEX IF NOT EXISTS idx_orders_region_customer ON ql_sandbox.orders (region, customer_id);

      CREATE TABLE IF NOT EXISTS ql_sandbox.polizas (
        poliza_id INT PRIMARY KEY,
        cliente_dni INT NOT NULL,
        ramo VARCHAR(15) NOT NULL,
        sucursal VARCHAR(20) NOT NULL,
        estado VARCHAR(10) NOT NULL,
        fecha_emision INT NOT NULL
      );

      CREATE TABLE IF NOT EXISTS ql_sandbox.cuotas (
        cuota_id INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
        poliza_id INT NOT NULL REFERENCES ql_sandbox.polizas(poliza_id),
        nro_cuota INT NOT NULL,
        fecha_vencimiento INT NOT NULL,
        importe NUMERIC(12, 2) NOT NULL,
        pagada CHAR(1) NOT NULL
      );

      CREATE TABLE IF NOT EXISTS ql_sandbox.siniestros (
        siniestro_id INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
        poliza_id INT NOT NULL REFERENCES ql_sandbox.polizas(poliza_id),
        fecha_ocurrencia INT NOT NULL,
        monto_reclamado NUMERIC(12, 2) NOT NULL,
        estado VARCHAR(10) NOT NULL
      );

      INSERT INTO ql_sandbox.polizas (poliza_id, cliente_dni, ramo, sucursal, estado, fecha_emision)
      SELECT g,
             25000000 + g * 13,
             CASE g % 4 WHEN 0 THEN 'AUTO' WHEN 1 THEN 'MOTO' WHEN 2 THEN 'HOGAR' ELSE 'VIDA' END,
             (ARRAY['MENDOZA','CORDOBA','SAN_JUAN','ROSARIO','CABA','SALTA','TUCUMAN'])[1 + (g % 7)],
             CASE WHEN g % 20 = 0 THEN 'ANULADA' ELSE 'VIGENTE' END,
             to_char(DATE '2025-01-01' + ((g * 7) % 730), 'YYYYMMDD')::int
      FROM generate_series(1, 1000) AS g
      ON CONFLICT DO NOTHING;

      INSERT INTO ql_sandbox.cuotas (poliza_id, nro_cuota, fecha_vencimiento, importe, pagada)
      SELECT p.poliza_id,
             c.nro,
             to_char(DATE '2026-01-10' + ((c.nro - 1) * INTERVAL '1 month'), 'YYYYMMDD')::int,
             (15000 + ((p.poliza_id * 137 + c.nro * 500) % 25000))::numeric(12, 2),
             CASE WHEN c.nro = 6 OR (c.nro >= 4 AND (p.poliza_id % 4) = 0) THEN 'N' ELSE 'S' END
      FROM ql_sandbox.polizas p
      CROSS JOIN generate_series(1, 6) AS c(nro);

      INSERT INTO ql_sandbox.siniestros (poliza_id, fecha_ocurrencia, monto_reclamado, estado)
      SELECT p.poliza_id,
             to_char(DATE '2026-01-05' + ((p.poliza_id * 11) % 180), 'YYYYMMDD')::int,
             (80000 + ((p.poliza_id * 1234) % 400000))::numeric(12, 2),
             CASE WHEN p.poliza_id % 2 = 0 THEN 'ABIERTO' ELSE 'CERRADO' END
      FROM ql_sandbox.polizas p
      WHERE p.poliza_id % 3 = 0;

      ANALYZE ql_sandbox.customers;
      ANALYZE ql_sandbox.orders;
      ANALYZE ql_sandbox.polizas;
      ANALYZE ql_sandbox.cuotas;
      ANALYZE ql_sandbox.siniestros;
    `);
    await this.safeVacuumAnalyze(db, 'customers');
    await this.safeVacuumAnalyze(db, 'orders');
    await this.safeVacuumAnalyze(db, 'polizas');
    await this.safeVacuumAnalyze(db, 'cuotas');
    await this.safeVacuumAnalyze(db, 'siniestros');
    return db;
  }

  private async safeVacuumAnalyze(db: any, table: string): Promise<void> {
    try {
      await db.query(`VACUUM ANALYZE ql_sandbox.${table}`);
    } catch {
      await db.query(`ANALYZE ql_sandbox.${table}`).catch(() => undefined);
    }
  }

  async explain(rawSql: string): Promise<ExplainResponseDto> {
    const safeSql = validateReadOnlySelectSql(rawSql);
    const db = await this.getDb();

    let explainPayload: unknown;
    let sampleRows: Record<string, unknown>[] = [];
    let columns: string[] = [];

    await db.exec('BEGIN READ ONLY');
    try {
      await db.exec("SET LOCAL statement_timeout = '5000'");
      const explainRes = await db.query(`EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ${safeSql}`);
      const firstRow = explainRes.rows[0] as Record<string, unknown>;
      explainPayload = firstRow['QUERY PLAN'];

      const sampleSql = `SELECT * FROM (${safeSql}) AS _ql_sample LIMIT 201`;
      const dataRes = await db.query(sampleSql);
      columns = (dataRes.fields ?? []).map((f: { name: string }) => f.name);
      sampleRows = (dataRes.rows ?? []) as Record<string, unknown>[];
    } finally {
      await db.exec('ROLLBACK');
    }

    const truncated = sampleRows.length > 200;
    const trimmedRows = truncated ? sampleRows.slice(0, 200) : sampleRows;
    const grid: QueryResultGridDto = {
      columns,
      rows: trimmedRows,
      returnedRows: trimmedRows.length,
      truncated,
    };

    const parsed = parseExplainJson(explainPayload);
    const schema = await this.getSchema();
    const diagnostics = evaluateDiagnostics(safeSql, parsed.planTree, parsed.summary, schema);
    const btreeVisualization = await this.buildBTreeFromPlan(parsed.planTree, safeSql).catch(() => null);

    return {
      sql: safeSql,
      summary: parsed.summary,
      planTree: parsed.planTree,
      rawPlanJson: parsed.rawPlanJson,
      grid,
      diagnostics,
      btreeVisualization,
    };
  }

  async compare(baseline: ExplainSummaryDto, candidateSql: string): Promise<CompareResponseDto> {
    const candidate = await this.explain(candidateSql);
    const comparison = comparePlans(baseline, candidate.summary);
    return { candidate, comparison };
  }

  async inspectBTree(
    sql: string,
    tableName?: string | null,
    preferredIndexName?: string | null
  ): Promise<BTreeVisualizationDto> {
    const analysis = await this.explain(sql);
    return this.buildBTreeFromPlan(analysis.planTree, analysis.sql, tableName, preferredIndexName);
  }

  private async buildBTreeFromPlan(
    rootPlan: ExplainPlanNodeDto,
    sql: string,
    requestedTable?: string | null,
    preferredIndexName?: string | null
  ): Promise<BTreeVisualizationDto> {
    const db = await this.getDb();
    const tableName = (requestedTable || findPrimaryRelation(rootPlan) || 'orders').toLowerCase();
    const preferredIdx = preferredIndexName || findPrimaryIndexName(rootPlan, tableName);

    const tableStatsRes = await db.query(
      `SELECT GREATEST(0, c.reltuples::bigint) AS est_rows, c.relpages
       FROM pg_class c
       JOIN pg_namespace n ON n.oid = c.relnamespace
       WHERE n.nspname = 'ql_sandbox' AND c.relname = $1 AND c.relkind = 'r'`,
      [tableName]
    );
    const stRow = (tableStatsRes.rows[0] ?? {}) as Record<string, unknown>;
    const estimatedRows = Number(stRow['est_rows'] ?? 0);
    const heapPages = Number(stRow['relpages'] ?? 0);

    const idxRes = await db.query(
      `SELECT indexname, indexdef
       FROM pg_indexes
       WHERE schemaname = 'ql_sandbox' AND tablename = $1
       ORDER BY CASE WHEN indexname LIKE 'idx_ql_exp_%' THEN 0 ELSE 1 END, indexname`,
      [tableName]
    );
    const indexes = (idxRes.rows ?? []) as { indexname: string; indexdef: string }[];
    const selected =
      (preferredIdx && indexes.find((i) => i.indexname.toLowerCase() === preferredIdx.toLowerCase())) ||
      indexes.find((i) => i.indexname.startsWith('idx_ql_exp_')) ||
      indexes[0] ||
      null;

    const keyColumns = selected ? parseKeyCols(selected.indexdef) : [];
    const includedColumns = selected ? parseIncludeCols(selected.indexdef) : [];
    const partialPredicate = selected ? parseWherePredicate(selected.indexdef) : null;
    const leadCol = keyColumns[0] ?? (tableName === 'customers' ? 'id' : 'customer_id');

    const colStatsRes = await db.query(
      `SELECT correlation, n_distinct, histogram_bounds::text AS hist, most_common_vals::text AS mcv
       FROM pg_stats
       WHERE schemaname = 'ql_sandbox' AND tablename = $1 AND attname = $2`,
      [tableName, leadCol]
    );
    const csRow = (colStatsRes.rows[0] ?? {}) as Record<string, unknown>;
    const hist = parsePgArray(csRow['hist'] ? String(csRow['hist']) : null);
    const mcv = parsePgArray(csRow['mcv'] ? String(csRow['mcv']) : null);

    const snapshot: IndexStatsSnapshot = {
      tableName,
      indexName: selected?.indexname ?? null,
      keyColumns,
      includedColumns,
      partialPredicate,
      heapPages,
      estimatedRows,
      correlation: Number(csRow['correlation'] ?? 0),
      nDistinct: Number(csRow['n_distinct'] ?? 0),
      sampleValues: hist.length > 0 ? hist : mcv,
      availableIndexes: indexes.map((i) => i.indexname),
    };

    return buildBTreeVisualization(rootPlan, snapshot, sql);
  }

  async createIndex(request: CreateIndexRequest): Promise<CreateIndexResponseDto> {
    const db = await this.getDb();
    const { indexName, ddl } = buildCreateIndexDdl(request);
    const safeTable = request.table.trim().toLowerCase().replace(/^ql_sandbox\./, '');
    await db.exec(ddl);
    await this.safeVacuumAnalyze(db, safeTable);
    return {
      indexName,
      tableName: safeTable,
      ddlStatement: ddl,
    };
  }

  async dropIndex(indexName: string): Promise<void> {
    if (!/^idx_ql_exp_[a-z0-9_]+$/i.test(indexName)) {
      throw new Error('Solo se pueden eliminar índices experimentales (idx_ql_exp_*).');
    }
    const db = await this.getDb();
    await db.exec(`DROP INDEX IF EXISTS ql_sandbox.${indexName};`);
    await this.safeVacuumAnalyze(db, 'orders');
  }

  async resetIndexes(): Promise<number> {
    const db = await this.getDb();
    const list = await this.listIndexes();
    let dropped = 0;
    for (const idx of list) {
      if (idx.experimentIndex) {
        await db.exec(`DROP INDEX IF EXISTS ql_sandbox.${idx.indexName};`);
        dropped += 1;
      }
    }
    if (dropped > 0) {
      for (const tbl of ['orders', 'customers', 'polizas', 'cuotas', 'siniestros']) {
        await this.safeVacuumAnalyze(db, tbl);
      }
    }
    return dropped;
  }

  async maintainTable(request: MaintainTableRequest): Promise<MaintainTableResponseDto> {
    const db = await this.getDb();
    const safeTable = request.table.trim().toLowerCase().replace(/[^a-z0-9_]/g, '');
    if (request.action === 'CLUSTER') {
      const safeIdx = (request.indexName ?? '').trim().toLowerCase().replace(/[^a-z0-9_]/g, '');
      await db.exec(`CLUSTER ql_sandbox.${safeTable} USING ${safeIdx}; ANALYZE ql_sandbox.${safeTable};`);
      return {
        table: safeTable,
        action: 'CLUSTER',
        message: `CLUSTER físico + ANALYZE ejecutado en ql_sandbox.${safeTable} usando ${safeIdx}.`,
      };
    }
    await this.safeVacuumAnalyze(db, safeTable);
    return {
      table: safeTable,
      action: 'ANALYZE',
      message: `ANALYZE completado en ql_sandbox.${safeTable}.`,
    };
  }

  async listIndexes(): Promise<IndexInfoDto[]> {
    const db = await this.getDb();
    const res = await db.query(
      `SELECT tablename,
              indexname,
              indexdef,
              COALESCE(pg_relation_size((quote_ident(schemaname) || '.' || quote_ident(indexname))::regclass), 0) AS size_bytes
       FROM pg_indexes
       WHERE schemaname = 'ql_sandbox'
       ORDER BY tablename, indexname`
    );
    return (res.rows as Record<string, unknown>[]).map((r) => {
      const name = String(r['indexname']);
      return {
        indexName: name,
        tableName: String(r['tablename']),
        indexDefinition: String(r['indexdef']),
        experimentIndex: name.startsWith('idx_ql_exp_'),
        sizeBytes: Number(r['size_bytes'] ?? 0),
      };
    });
  }

  async getSchema(): Promise<TableSchemaDto[]> {
    const db = await this.getDb();
    const tablesRes = await db.query(
      `SELECT c.relname,
              GREATEST(0, c.reltuples::bigint) AS est_rows,
              c.relpages,
              pg_relation_size(c.oid) AS table_size_bytes
       FROM pg_class c
       JOIN pg_namespace n ON n.oid = c.relnamespace
       WHERE n.nspname = 'ql_sandbox' AND c.relkind = 'r'
       ORDER BY c.relname`
    );
    const colsRes = await db.query(
      `SELECT table_name, column_name, data_type, is_nullable
       FROM information_schema.columns
       WHERE table_schema = 'ql_sandbox'
       ORDER BY table_name, ordinal_position`
    );
    const indexes = await this.listIndexes();

    const colsByTable = new Map<string, { name: string; dataType: string; nullable: boolean }[]>();
    for (const c of colsRes.rows as Record<string, unknown>[]) {
      const tbl = String(c['table_name']);
      const list = colsByTable.get(tbl) ?? [];
      list.push({
        name: String(c['column_name']),
        dataType: String(c['data_type']),
        nullable: String(c['is_nullable']).toUpperCase() === 'YES',
      });
      colsByTable.set(tbl, list);
    }

    return (tablesRes.rows as Record<string, unknown>[]).map((t) => {
      const tableName = String(t['relname']);
      return {
        schemaName: 'ql_sandbox',
        tableName,
        estimatedRows: Number(t['est_rows'] ?? 0),
        heapPages: Number(t['relpages'] ?? 0),
        columns: colsByTable.get(tableName) ?? [],
        indexes: indexes.filter((i) => i.tableName === tableName),
        tableSizeBytes: Number(t['table_size_bytes'] ?? 0),
      };
    });
  }

  async getChallenges(): Promise<ChallengeDto[]> {
    return CHALLENGES_CATALOG;
  }

  async askAiCoach(request: AiCoachRequest): Promise<AiCoachResponseDto> {
    return buildDeterministicAiAdvice(request);
  }

  async checkHealth(): Promise<DepsHealthDto> {
    await this.getDb();
    return {
      postgresAvailable: true,
      postgresMessage: 'PostgreSQL WASM en navegador ($0.00)',
      ollamaAvailable: false,
      ollamaModel: 'wasm',
    };
  }

  async getConnectionStatus(): Promise<ConnectionStatusDto> {
    return {
      external: false,
      host: 'browser-wasm',
      port: 0,
      database: 'pglite',
      schema: 'ql_sandbox',
      tableCount: 5,
      message: 'Demo Navegador en WASM (datos de ejemplo en RAM)',
    };
  }

  async connectExternal(_request: ExternalConnectionRequest): Promise<ConnectionStatusDto> {
    throw new Error('La conexión a PostgreSQL externo solo está disponible en el modo "PostgreSQL Local".');
  }

  async disconnectExternal(): Promise<ConnectionStatusDto> {
    return this.getConnectionStatus();
  }
}

function findPrimaryRelation(root: ExplainPlanNodeDto): string | null {
  if (root.relationName) return root.relationName;
  for (const c of root.children) {
    const r = findPrimaryRelation(c);
    if (r) return r;
  }
  return null;
}

function findPrimaryIndexName(root: ExplainPlanNodeDto, tableName: string): string | null {
  if (root.relationName?.toLowerCase() === tableName.toLowerCase()) {
    if (root.indexName) return root.indexName;
    const childWithIndex = root.children.find((c) => Boolean(c.indexName));
    if (childWithIndex?.indexName) return childWithIndex.indexName;
  }
  for (const c of root.children) {
    const r = findPrimaryIndexName(c, tableName);
    if (r) return r;
  }
  return null;
}

function parseKeyCols(def: string): string[] {
  const withoutInc = def.replace(/INCLUDE\s*\([^()]+\)/i, '');
  const m = withoutInc.match(/\(([^()]+)\)/);
  if (!m) return [];
  return m[1]
    .split(',')
    .map((s) => s.trim().split(/\s+/)[0].replace(/"/g, ''))
    .filter(Boolean);
}

function parseIncludeCols(def: string): string[] {
  const m = def.match(/INCLUDE\s*\(([^()]+)\)/i);
  if (!m) return [];
  return m[1]
    .split(',')
    .map((s) => s.trim().split(/\s+/)[0].replace(/"/g, ''))
    .filter(Boolean);
}

function parseWherePredicate(def: string): string | null {
  const m = def.match(/\bWHERE\s+(.+)$/i);
  return m ? m[1].trim() : null;
}

function parsePgArray(raw: string | null): string[] {
  if (!raw) return [];
  const inner = raw.trim().replace(/^\{/, '').replace(/\}$/, '').trim();
  if (!inner) return [];
  return inner.split(',').map((s) => s.replace(/^"|"$/g, '').trim()).filter(Boolean);
}
