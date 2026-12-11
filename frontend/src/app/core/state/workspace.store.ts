import { computed, inject, Injectable, signal } from '@angular/core';
import { BACKEND_ENGINE, PGLITE_ENGINE, QueryEnginePort } from '../engine/query-engine.port';
import { CHALLENGES_CATALOG } from '../engine/pglite';
import {
  AiCoachResponseDto,
  BTreeVisualizationDto,
  ChallengeDto,
  ConnectionStatusDto,
  CreateIndexRequest,
  DepsHealthDto,
  EngineMode,
  ExplainMetricMode,
  ExplainPlanNodeDto,
  ExplainResponseDto,
  ExplainSummaryDto,
  ExternalConnectionRequest,
  IndexInfoDto,
  PlanComparisonDto,
  TableSchemaDto,
} from '../models/querylandia.models';

export const FREE_SQL_MODE_ID = '__free__';

@Injectable({ providedIn: 'root' })
export class WorkspaceStore {
  private readonly backendEngine = inject(BACKEND_ENGINE);
  private readonly pgliteEngine = inject(PGLITE_ENGINE);

  readonly themeMode = signal<'dark' | 'light'>('dark');
  readonly engineMode = signal<EngineMode>('pglite');
  readonly initializing = signal<boolean>(true);
  readonly analyzing = signal<boolean>(false);
  readonly applyingIndex = signal<boolean>(false);
  readonly aiLoading = signal<boolean>(false);
  readonly aiDrawerOpen = signal<boolean>(false);
  readonly hintVisible = signal<boolean>(false);
  readonly indexBuilderOpen = signal<boolean>(false);
  readonly db2GuideOpen = signal<boolean>(false);
  readonly connectionModalOpen = signal<boolean>(false);
  readonly connectingDb = signal<boolean>(false);

  readonly metricMode = signal<ExplainMetricMode>('blocks');
  readonly challenges = signal<ChallengeDto[]>(CHALLENGES_CATALOG);
  readonly selectedChallengeId = signal<string>(CHALLENGES_CATALOG[1].id);
  readonly sql = signal<string>(CHALLENGES_CATALOG[1].initialSql);
  readonly schema = signal<TableSchemaDto[]>([]);
  readonly indexes = signal<IndexInfoDto[]>([]);
  readonly health = signal<DepsHealthDto>({
    postgresAvailable: true,
    postgresMessage: 'Inicializando PostgreSQL en navegador...',
    ollamaAvailable: false,
    ollamaModel: 'wasm',
  });
  readonly connectionStatus = signal<ConnectionStatusDto>({
    external: false,
    host: 'localhost',
    port: 5432,
    database: 'querylandia',
    schema: 'ql_sandbox',
    tableCount: 5,
    message: 'Sandbox local (ql_sandbox)',
  });

  readonly currentExplain = signal<ExplainResponseDto | null>(null);
  readonly baselineSummary = signal<ExplainSummaryDto | null>(null);
  readonly comparison = signal<PlanComparisonDto | null>(null);
  readonly selectedNodeId = signal<string | null>(null);
  readonly btree = signal<BTreeVisualizationDto | null>(null);
  readonly aiResponse = signal<AiCoachResponseDto | null>(null);
  readonly lastCreatedIndexName = signal<string | null>(null);
  readonly maintenanceNotice = signal<string | null>(null);
  readonly lastRunStamp = signal<string | null>(null);
  readonly errorBanner = signal<string | null>(null);

  readonly isFreeSqlMode = computed<boolean>(() => this.selectedChallengeId() === FREE_SQL_MODE_ID);
  readonly isExternalDb = computed<boolean>(
    () => this.engineMode() === 'backend' && this.connectionStatus().external
  );

  readonly selectedChallenge = computed<ChallengeDto | null>(() =>
    this.selectedChallengeId() === FREE_SQL_MODE_ID
      ? null
      : (this.challenges().find((c) => c.id === this.selectedChallengeId()) ?? null)
  );

  readonly diagnosticCount = computed(() => this.currentExplain()?.diagnostics.length ?? 0);

  readonly challengeCompleted = computed<boolean>(() => {
    const explain = this.currentExplain();
    const ch = this.selectedChallenge();
    if (!explain || !ch) return false;
    const s = explain.summary;
    if (ch.id === 'challenge-1') {
      return (
        s.totalSharedBlocks <= ch.targetMaxBlocks &&
        !s.hasSeqScan &&
        s.totalRowsRemovedByFilter === 0
      );
    }
    if (ch.id === 'challenge-3') {
      return s.totalSharedBlocks <= ch.targetMaxBlocks && s.hasIndexOnlyScan;
    }
    const modifiedQueryOrIndex =
      this.indexes().some((i) => i.experimentIndex) ||
      normalizeSqlForCompare(this.sql()) !== normalizeSqlForCompare(ch.initialSql);
    const baseline = this.baselineSummary();
    const improvedOrClean = !baseline || s.totalSharedBlocks < baseline.totalSharedBlocks;
    return modifiedQueryOrIndex && improvedOrClean && s.totalSharedBlocks <= ch.targetMaxBlocks;
  });

  private activeEngine(): QueryEnginePort {
    return this.engineMode() === 'backend' ? this.backendEngine : this.pgliteEngine;
  }

  async initialize(): Promise<void> {
    this.initializing.set(true);
    this.errorBanner.set(null);
    try {
      const detectedBackend = await this.probeBackend();
      this.engineMode.set(detectedBackend ? 'backend' : 'pglite');
      await this.loadEngineContext();
      await this.runExplain();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.initializing.set(false);
    }
  }

  private async probeBackend(): Promise<boolean> {
    if (
      typeof window !== 'undefined' &&
      window.location?.hostname &&
      !['localhost', '127.0.0.1'].includes(window.location.hostname)
    ) {
      return false;
    }
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      const timeout = new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new Error('timeout')), 1400);
      });
      const res = await Promise.race([this.backendEngine.checkHealth(), timeout]);
      if (res.postgresAvailable) {
        this.health.set(res);
        return true;
      }
      return false;
    } catch {
      return false;
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async switchEngineMode(mode: EngineMode): Promise<void> {
    if (this.engineMode() === mode) return;
    this.engineMode.set(mode);
    this.baselineSummary.set(null);
    this.comparison.set(null);
    this.aiResponse.set(null);
    this.lastCreatedIndexName.set(null);
    this.initializing.set(true);
    this.errorBanner.set(null);
    try {
      await this.loadEngineContext();
      await this.runExplain();
    } catch (err) {
      if (mode === 'backend') {
        this.health.set({
          postgresAvailable: false,
          postgresMessage: 'PostgreSQL Local no accesible (:8080)',
          ollamaAvailable: false,
          ollamaModel: 'offline',
        });
        this.currentExplain.set(null);
        this.btree.set(null);
        this.schema.set([]);
        this.indexes.set([]);
        this.errorBanner.set(
          'PostgreSQL Local (:8080) no accesible. Levantá monolith-local + Docker PostgreSQL 17 o volvé a "Demo Navegador".'
        );
      } else {
        this.errorBanner.set(err instanceof Error ? err.message : String(err));
      }
    } finally {
      this.initializing.set(false);
    }
  }

  private async loadEngineContext(): Promise<void> {
    const engine = this.activeEngine();
    const [health, challenges, schema, indexes, connStatus] = await Promise.all([
      engine.checkHealth(),
      engine.getChallenges(),
      engine.getSchema(),
      engine.listIndexes(),
      engine.getConnectionStatus(),
    ]);
    this.health.set(health);
    if (challenges.length > 0) {
      this.challenges.set(challenges);
    }
    this.schema.set(schema);
    this.indexes.set(indexes);
    this.connectionStatus.set(connStatus);
  }

  toggleConnectionModal(open?: boolean): void {
    this.connectionModalOpen.set(open ?? !this.connectionModalOpen());
  }

  async connectExternalDb(request: ExternalConnectionRequest): Promise<void> {
    this.connectingDb.set(true);
    this.errorBanner.set(null);
    this.maintenanceNotice.set(null);
    try {
      const status = await this.activeEngine().connectExternal(request);
      this.connectionStatus.set(status);
      this.connectionModalOpen.set(false);
      this.selectedChallengeId.set(FREE_SQL_MODE_ID);
      this.baselineSummary.set(null);
      this.comparison.set(null);
      this.aiResponse.set(null);
      this.lastCreatedIndexName.set(null);
      this.hintVisible.set(false);
      await this.refreshCatalog();
      const firstTable = this.schema()[0];
      if (firstTable) {
        this.sql.set(`SELECT * FROM ${status.schema}.${firstTable.tableName} LIMIT 20;`);
      }
      await this.runExplain();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.connectingDb.set(false);
    }
  }

  async disconnectExternalDb(): Promise<void> {
    this.connectingDb.set(true);
    this.errorBanner.set(null);
    this.maintenanceNotice.set(null);
    try {
      const status = await this.activeEngine().disconnectExternal();
      this.connectionStatus.set(status);
      this.connectionModalOpen.set(false);
      this.baselineSummary.set(null);
      this.comparison.set(null);
      this.aiResponse.set(null);
      this.lastCreatedIndexName.set(null);
      await this.refreshCatalog();
      await this.selectChallenge(CHALLENGES_CATALOG[1].id);
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.connectingDb.set(false);
    }
  }

  async selectChallenge(id: string): Promise<void> {
    if (id === FREE_SQL_MODE_ID) {
      this.selectedChallengeId.set(FREE_SQL_MODE_ID);
      this.baselineSummary.set(null);
      this.comparison.set(null);
      this.aiResponse.set(null);
      this.hintVisible.set(false);
      this.errorBanner.set(null);
      return;
    }
    const ch = this.challenges().find((c) => c.id === id);
    if (!ch) return;
    this.selectedChallengeId.set(ch.id);
    this.sql.set(ch.initialSql);
    this.baselineSummary.set(null);
    this.comparison.set(null);
    this.aiResponse.set(null);
    this.hintVisible.set(false);
    this.errorBanner.set(null);
    await this.runExplain();
  }

  toggleHint(): void {
    this.hintVisible.update((v) => !v);
  }

  toggleIndexBuilder(open?: boolean): void {
    this.indexBuilderOpen.set(open ?? !this.indexBuilderOpen());
  }

  toggleDb2Guide(open?: boolean): void {
    this.db2GuideOpen.set(open ?? !this.db2GuideOpen());
  }

  toggleTheme(): void {
    const next = this.themeMode() === 'dark' ? 'light' : 'dark';
    this.themeMode.set(next);
    if (typeof document !== 'undefined') {
      document.documentElement.classList.toggle('light-theme', next === 'light');
    }
  }

  updateSql(nextSql: string): void {
    this.sql.set(nextSql);
  }

  setMetricMode(mode: ExplainMetricMode): void {
    this.metricMode.set(mode);
  }

  toggleAiDrawer(open?: boolean): void {
    const next = open ?? !this.aiDrawerOpen();
    this.aiDrawerOpen.set(next);
  }

  pinBaseline(): void {
    const current = this.currentExplain();
    if (!current) return;
    this.baselineSummary.set(current.summary);
    this.comparison.set(null);
  }

  clearBaseline(): void {
    this.baselineSummary.set(null);
    this.comparison.set(null);
  }

  async runExplain(): Promise<void> {
    this.analyzing.set(true);
    this.errorBanner.set(null);
    try {
      const engine = this.activeEngine();
      const baseline = this.baselineSummary();
      if (baseline) {
        const res = await engine.compare(baseline, this.sql());
        this.currentExplain.set(res.candidate);
        this.comparison.set(res.comparison);
        this.btree.set(res.candidate.btreeVisualization ?? null);
        this.selectedNodeId.set(pickDefaultFocusNode(res.candidate.planTree));
        this.stampRun(res.candidate.summary.executionTimeMs);
      } else {
        const res = await engine.explain(this.sql());
        this.currentExplain.set(res);
        this.comparison.set(null);
        this.btree.set(res.btreeVisualization ?? null);
        this.selectedNodeId.set(pickDefaultFocusNode(res.planTree));
        this.stampRun(res.summary.executionTimeMs);
      }
      await this.refreshCatalog();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.analyzing.set(false);
    }
  }

  async selectNode(node: ExplainPlanNodeDto): Promise<void> {
    this.selectedNodeId.set(node.id);
    const tableName =
      node.relationName ?? findRelationForNode(this.currentExplain()?.planTree, node.id);
    const indexName =
      node.indexName ?? node.children.find((c) => Boolean(c.indexName))?.indexName ?? null;
    if (!tableName && !indexName) return;
    try {
      const viz = await this.activeEngine().inspectBTree(this.sql(), tableName, indexName);
      this.btree.set(viz);
    } catch {
      // Keep current visualization on transient error
    }
  }

  async applySuggestedIndexAndMeasure(request: CreateIndexRequest): Promise<void> {
    const current = this.currentExplain();
    if (current && !this.baselineSummary()) {
      this.baselineSummary.set(current.summary);
    }
    this.applyingIndex.set(true);
    this.errorBanner.set(null);
    this.aiResponse.set(null);
    try {
      const engine = this.activeEngine();
      const created = await engine.createIndex(request);
      this.lastCreatedIndexName.set(created.indexName);
      await this.refreshCatalog();
      await this.runExplain();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.applyingIndex.set(false);
    }
  }

  async applySuggestedSqlAndMeasure(rewrittenSql: string): Promise<void> {
    const current = this.currentExplain();
    if (current && !this.baselineSummary()) {
      this.baselineSummary.set(current.summary);
    }
    this.aiResponse.set(null);
    this.sql.set(rewrittenSql);
    await this.runExplain();
  }

  async revertLastIndex(): Promise<void> {
    const name = this.lastCreatedIndexName();
    if (!name) return;
    await this.dropIndex(name);
    this.lastCreatedIndexName.set(null);
  }

  async dropIndex(indexName: string): Promise<void> {
    this.applyingIndex.set(true);
    this.errorBanner.set(null);
    this.aiResponse.set(null);
    try {
      await this.activeEngine().dropIndex(indexName);
      if (this.lastCreatedIndexName() === indexName) {
        this.lastCreatedIndexName.set(null);
      }
      await this.refreshCatalog();
      await this.runExplain();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.applyingIndex.set(false);
    }
  }

  async maintainTable(
    table: string,
    action: 'ANALYZE' | 'CLUSTER',
    indexName?: string | null
  ): Promise<void> {
    this.applyingIndex.set(true);
    this.errorBanner.set(null);
    this.maintenanceNotice.set(null);
    try {
      const res = await this.activeEngine().maintainTable({
        table,
        action,
        indexName: indexName ?? null,
      });
      this.maintenanceNotice.set(res.message);
      await this.refreshCatalog();
      await this.runExplain();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.applyingIndex.set(false);
    }
  }

  async resetSandbox(): Promise<void> {
    this.applyingIndex.set(true);
    this.errorBanner.set(null);
    this.maintenanceNotice.set(null);
    try {
      await this.activeEngine().resetIndexes();
      this.lastCreatedIndexName.set(null);
      this.baselineSummary.set(null);
      this.comparison.set(null);
      this.aiResponse.set(null);
      this.hintVisible.set(false);
      await this.refreshCatalog();
      await this.runExplain();
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.applyingIndex.set(false);
    }
  }

  async askAiCoach(userQuestion?: string): Promise<void> {
    this.aiDrawerOpen.set(true);
    const explain = this.currentExplain();
    if (!explain) return;
    this.aiLoading.set(true);
    this.errorBanner.set(null);
    try {
      const response = await this.activeEngine().askAiCoach({
        sql: explain.sql,
        summary: explain.summary,
        diagnostics: explain.diagnostics,
        schema: this.schema(),
        userQuestion: userQuestion ?? null,
      });
      this.aiResponse.set(response);
    } catch (err) {
      this.errorBanner.set(err instanceof Error ? err.message : String(err));
    } finally {
      this.aiLoading.set(false);
    }
  }

  private stampRun(execMs: number): void {
    const now = new Date();
    const hh = String(now.getHours()).padStart(2, '0');
    const mm = String(now.getMinutes()).padStart(2, '0');
    const ss = String(now.getSeconds()).padStart(2, '0');
    this.lastRunStamp.set(`✓ ${hh}:${mm}:${ss} · ${execMs.toFixed(2)} ms`);
  }

  private async refreshCatalog(): Promise<void> {
    try {
      const engine = this.activeEngine();
      const [schema, indexes] = await Promise.all([engine.getSchema(), engine.listIndexes()]);
      this.schema.set(schema);
      this.indexes.set(indexes);
    } catch {
      // Ignore transient metadata refresh errors
    }
  }
}

function pickDefaultFocusNode(root: ExplainPlanNodeDto): string {
  const stack: ExplainPlanNodeDto[] = [root];
  while (stack.length > 0) {
    const cur = stack.shift()!;
    if (cur.relationName) return cur.id;
    stack.push(...cur.children);
  }
  return root.id;
}

function findRelationForNode(
  root: ExplainPlanNodeDto | undefined,
  targetId: string,
  inheritedRelation: string | null = null
): string | null {
  if (!root) return null;
  const currentRel = root.relationName ?? inheritedRelation;
  if (root.id === targetId) {
    return currentRel ?? pickFirstDescendantRelation(root);
  }
  for (const child of root.children) {
    const found = findRelationForNode(child, targetId, currentRel);
    if (found) return found;
  }
  return null;
}

function pickFirstDescendantRelation(node: ExplainPlanNodeDto): string | null {
  if (node.relationName) return node.relationName;
  for (const child of node.children) {
    const rel = pickFirstDescendantRelation(child);
    if (rel) return rel;
  }
  return null;
}

function normalizeSqlForCompare(raw: string): string {
  return raw.replace(/\s+/g, ' ').replace(/;\s*$/, '').trim().toLowerCase();
}
