import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { CreateIndexRequest, IndexMethod } from '../../core/models/querylandia.models';
import { WorkspaceStore } from '../../core/state/workspace.store';

export interface KeyColumnEntry {
  name: string;
  desc: boolean;
}

const FALLBACK_COLUMNS: Record<string, string[]> = {
  orders: ['id', 'customer_id', 'status', 'region', 'created_at', 'total_amount', 'notes'],
  customers: ['id', 'full_name', 'tier', 'created_at'],
  polizas: ['poliza_id', 'cliente_dni', 'ramo', 'sucursal', 'estado', 'fecha_emision'],
  cuotas: ['cuota_id', 'poliza_id', 'nro_cuota', 'fecha_vencimiento', 'importe', 'pagada'],
  siniestros: ['siniestro_id', 'poliza_id', 'fecha_ocurrencia', 'monto_reclamado', 'estado'],
};

@Component({
  selector: 'app-index-builder-modal',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './index-builder-modal.component.html',
  styleUrl: './index-builder-modal.component.scss',
})
export class IndexBuilderModalComponent {
  readonly store = inject(WorkspaceStore);

  readonly table = signal<string>('orders');
  readonly keyColumns = signal<KeyColumnEntry[]>([{ name: 'customer_id', desc: false }]);
  readonly includeColumns = signal<string[]>([]);
  readonly partialColumn = signal<string>('');
  readonly partialValue = signal<string>('');
  readonly pendingColumnToAdd = signal<string>('created_at');

  readonly tableOptions = computed<string[]>(() => {
    const names = this.store.schema().map((t) => t.tableName);
    return names.length > 0 ? names : Object.keys(FALLBACK_COLUMNS);
  });

  readonly availableColumns = computed<string[]>(() => {
    const tbl = this.table();
    const match = this.store.schema().find((t) => t.tableName.toLowerCase() === tbl.toLowerCase());
    if (match && match.columns.length > 0) {
      return match.columns.map((c) => c.name);
    }
    return FALLBACK_COLUMNS[tbl] ?? ['id'];
  });

  readonly remainingKeyCandidates = computed<string[]>(() => {
    const chosen = new Set(this.keyColumns().map((k) => k.name));
    return this.availableColumns().filter((c) => !chosen.has(c));
  });

  readonly includeCandidates = computed<string[]>(() => {
    const chosen = new Set(this.keyColumns().map((k) => k.name));
    return this.availableColumns().filter((c) => !chosen.has(c));
  });

  readonly ddlPreview = computed<string>(() => {
    const keys = this.keyColumns();
    if (keys.length === 0) {
      return '-- Seleccioná al menos 1 columna clave para el índice';
    }
    const keysSql = keys.map((k) => (k.desc ? `${k.name} DESC` : k.name)).join(', ');
    let ddl = `CREATE INDEX idx_ql_exp_custom ON ql_sandbox.${this.table()} USING btree (${keysSql})`;
    const inc = this.includeColumns();
    if (inc.length > 0) {
      ddl += ` INCLUDE (${inc.join(', ')})`;
    }
    const pCol = this.partialColumn().trim();
    const pVal = this.partialValue().trim();
    if (pCol && pVal) {
      ddl += ` WHERE ${pCol} = '${pVal}'`;
    }
    return `${ddl};`;
  });

  onTableChange(event: Event): void {
    const next = (event.target as HTMLSelectElement).value || 'orders';
    this.table.set(next);
    const cols = this.availableColumns();
    this.keyColumns.set([{ name: cols[0] ?? 'id', desc: false }]);
    this.includeColumns.set([]);
    this.partialColumn.set('');
    this.partialValue.set('');
    this.syncPendingCandidate();
  }

  onPendingColumnChange(event: Event): void {
    this.pendingColumnToAdd.set((event.target as HTMLSelectElement).value);
  }

  addKeyColumn(): void {
    const current = this.keyColumns();
    if (current.length >= 4) return;
    const candidate = this.pendingColumnToAdd();
    const validCandidate = this.remainingKeyCandidates().includes(candidate)
      ? candidate
      : this.remainingKeyCandidates()[0];
    if (!validCandidate) return;
    this.keyColumns.set([...current, { name: validCandidate, desc: false }]);
    this.includeColumns.update((list) => list.filter((c) => c !== validCandidate));
    this.syncPendingCandidate();
  }

  toggleKeyDirection(index: number): void {
    this.keyColumns.update((list) =>
      list.map((item, i) => (i === index ? { ...item, desc: !item.desc } : item))
    );
  }

  moveKeyColumn(index: number, delta: -1 | 1): void {
    this.keyColumns.update((list) => {
      const target = index + delta;
      if (target < 0 || target >= list.length) return list;
      const copy = [...list];
      const [moved] = copy.splice(index, 1);
      copy.splice(target, 0, moved);
      return copy;
    });
  }

  removeKeyColumn(index: number): void {
    this.keyColumns.update((list) => list.filter((_, i) => i !== index));
    this.syncPendingCandidate();
  }

  toggleIncludeColumn(col: string): void {
    this.includeColumns.update((list) =>
      list.includes(col) ? list.filter((c) => c !== col) : list.length < 6 ? [...list, col] : list
    );
  }

  onPartialColumnChange(event: Event): void {
    this.partialColumn.set((event.target as HTMLSelectElement).value);
  }

  onPartialValueInput(event: Event): void {
    this.partialValue.set((event.target as HTMLInputElement).value);
  }

  buildRequest(): CreateIndexRequest {
    const keys = this.keyColumns().map((k) => (k.desc ? `${k.name}:desc` : k.name));
    const pCol = this.partialColumn().trim();
    const pVal = this.partialValue().trim();
    return {
      table: this.table(),
      keyColumns: keys,
      includeColumns: this.includeColumns(),
      partialColumn: pCol || null,
      partialValue: pCol && pVal ? pVal : null,
      method: 'BTREE' as IndexMethod,
    };
  }

  async submit(): Promise<void> {
    if (this.keyColumns().length === 0) return;
    await this.store.applySuggestedIndexAndMeasure(this.buildRequest());
    if (!this.store.errorBanner()) {
      this.store.toggleIndexBuilder(false);
    }
  }

  private syncPendingCandidate(): void {
    const rem = this.remainingKeyCandidates();
    if (rem.length > 0 && !rem.includes(this.pendingColumnToAdd())) {
      this.pendingColumnToAdd.set(rem[0]);
    }
  }
}
