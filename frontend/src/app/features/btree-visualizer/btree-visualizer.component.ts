import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { BTreeNodeDto } from '../../core/models/querylandia.models';
import { WorkspaceStore } from '../../core/state/workspace.store';
import { EmptyStateComponent } from '../../shared/ui/empty-state/empty-state.component';
import { MetricChipComponent } from '../../shared/ui/metric-chip/metric-chip.component';
import { PanelHeaderComponent } from '../../shared/ui/panel-header/panel-header.component';
import { StatusBadgeComponent } from '../../shared/ui/status-badge/status-badge.component';

interface SvgBox {
  node: BTreeNodeDto;
  x: number;
  y: number;
  w: number;
  h: number;
  line1: string;
  line2: string | null;
  subLabel: string | null;
  tooltip: string;
}

@Component({
  selector: 'app-btree-visualizer',
  imports: [PanelHeaderComponent, StatusBadgeComponent, MetricChipComponent, EmptyStateComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './btree-visualizer.component.html',
  styleUrl: './btree-visualizer.component.scss',
})
export class BTreeVisualizerComponent {
  readonly store = inject(WorkspaceStore);

  readonly isPhysicalPageInspect = computed(() => this.store.btree()?.inspectionSource === 'PAGEINSPECT');

  readonly headerSubtitle = computed(() => {
    const bt = this.store.btree();
    if (!bt) return 'Inspección B+Tree del índice elegido';
    if (bt.inspectionSource === 'PAGEINSPECT') {
      const rootTxt = bt.rootBlock != null ? `Root Blk #${bt.rootBlock}` : 'Root en disco';
      const pgsTxt = bt.totalIndexPages != null ? ` · ${bt.totalIndexPages} págs físicas` : '';
      return `Páginas físicas reales (pageinspect) · ${rootTxt}${pgsTxt}`;
    }
    return 'Estimado en vivo desde pg_indexes + cuantiles de pg_stats';
  });

  readonly positionedNodes = computed<SvgBox[]>(() => {
    const bt = this.store.btree();
    if (!bt) return [];

    const roots = bt.nodes.filter((n) => n.level === 0);
    const branches = bt.nodes.filter((n) => n.level === 1);
    const leaves = bt.nodes.filter((n) => n.level === 2);
    const hasBranches = branches.length > 0;
    const boxes: SvgBox[] = [];

    // Level 0 (Root)
    for (const node of roots) {
      const w = 220;
      const h = 42;
      const x = (660 - w) / 2;
      const y = 12;
      boxes.push(this.toBox(node, x, y, w, h, true));
    }

    // Level 1 (Internal Branches, when treeHeight >= 3)
    if (hasBranches) {
      const n = branches.length;
      const w = Math.min(140, Math.floor((600 - (n - 1) * 18) / n));
      const gap = Math.floor((660 - n * w) / (n + 1));
      branches.forEach((node, idx) => {
        const x = gap + idx * (w + gap);
        boxes.push(this.toBox(node, x, 74, w, 36, false));
      });
    }

    // Level 2 (Leaf pages)
    if (leaves.length > 0) {
      const n = leaves.length;
      const gap = n > 1 ? 10 : 0;
      const w = n === 1 ? 210 : Math.min(130, Math.floor((640 - (n - 1) * gap) / n));
      const totalW = n * w + (n - 1) * gap;
      const startX = Math.floor((660 - totalW) / 2);
      const y = hasBranches ? 134 : 96;
      const h = 52;
      leaves.forEach((node, idx) => {
        const x = startX + idx * (w + gap);
        boxes.push(this.toBox(node, x, y, w, h, false));
      });
    }

    return boxes;
  });

  readonly positionedEdges = computed(() => {
    const bt = this.store.btree();
    if (!bt) return [];
    const byId = new Map(this.positionedNodes().map((b) => [b.node.id, b]));
    return bt.edges
      .map((e, i) => {
        const from = byId.get(e.fromId);
        const to = byId.get(e.toId);
        if (!from || !to) return null;
        if (e.horizontal) {
          return {
            id: `${e.fromId}-${e.toId}-${i}`,
            x1: from.x + from.w,
            y1: from.y + from.h / 2,
            x2: to.x,
            y2: to.y + to.h / 2,
            highlighted: e.highlighted,
            horizontal: true,
          };
        }
        return {
          id: `${e.fromId}-${e.toId}-${i}`,
          x1: from.x + from.w / 2,
          y1: from.y + from.h,
          x2: to.x + to.w / 2,
          y2: to.y,
          highlighted: e.highlighted,
          horizontal: false,
        };
      })
      .filter((x): x is NonNullable<typeof x> => x !== null);
  });

  readonly flowSummary = computed<string>(() => {
    const bt = this.store.btree();
    if (!bt) return '';
    const hasBranch = bt.nodes.some((n) => n.level === 1);
    const path = hasBranch ? 'Root → Branch → Leaf' : 'Root → Leaf';
    switch (bt.accessMode) {
      case 'INDEX_ONLY_SCAN':
        return `Flujo activo: ${path} → 0 Heap (All-Visible VM)`;
      case 'INDEX_SCAN_RANGE':
        return `Flujo activo: ${path} (↔ hojas) → Heap TID`;
      case 'INDEX_SCAN_EQ':
        return `Flujo activo: ${path} → Heap TID`;
      default:
        return 'Flujo activo: B+Tree omitido → Lectura completa del Heap (Seq Scan)';
    }
  });

  readonly tidConnector = computed<{ x: number; y1: number } | null>(() => {
    const bt = this.store.btree();
    if (!bt || (bt.accessMode !== 'INDEX_SCAN_EQ' && bt.accessMode !== 'INDEX_SCAN_RANGE')) {
      return null;
    }
    const firstLeaf =
      this.positionedNodes().find((b) => b.node.level === 2 && b.node.highlighted) ??
      this.positionedNodes().find((b) => b.node.level === 2);
    if (!firstLeaf) return null;
    return { x: firstLeaf.x + firstLeaf.w / 2, y1: firstLeaf.y + firstLeaf.h };
  });

  isIndexActive(mode: string): boolean {
    return mode === 'INDEX_ONLY_SCAN' || mode === 'INDEX_SCAN_EQ' || mode === 'INDEX_SCAN_RANGE';
  }

  private toBox(node: BTreeNodeDto, x: number, y: number, w: number, h: number, wide: boolean): SvgBox {
    const keys = node.keys ?? [];
    const maxLen = wide ? 15 : node.level === 1 ? 16 : 12;
    let line1 = '';
    let line2: string | null = null;

    if (wide || node.level === 1) {
      const joined = keys.map((k) => this.compactKey(k, maxLen)).join(' | ');
      line1 = joined || '?';
    } else {
      line1 = keys[0] ? this.compactKey(keys[0], maxLen) : '?';
      line2 = keys[1] ? `.. ${this.compactKey(keys[1], maxLen - 2)}` : null;
    }

    const rawSub = node.badge ?? (node.level === 2 ? 'Leaf' : null);
    const subLabel = rawSub ? this.compactKey(rawSub, wide ? 30 : 16) : null;
    const tooltip = [keys.join(' .. '), node.badge].filter(Boolean).join(' — ');
    return { node, x, y, w, h, line1, line2, subLabel, tooltip };
  }

  private compactKey(value: string, maxLen: number): string {
    const clean = value.trim();
    if (clean.length <= maxLen) return clean;
    return `${clean.slice(0, maxLen - 1)}…`;
  }
}
