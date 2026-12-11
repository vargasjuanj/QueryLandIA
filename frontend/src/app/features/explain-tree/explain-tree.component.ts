import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ExplainMetricMode, ExplainPlanNodeDto } from '../../core/models/querylandia.models';
import { WorkspaceStore } from '../../core/state/workspace.store';
import { EmptyStateComponent } from '../../shared/ui/empty-state/empty-state.component';
import { MetricChipComponent } from '../../shared/ui/metric-chip/metric-chip.component';
import { BadgeTone, StatusBadgeComponent } from '../../shared/ui/status-badge/status-badge.component';
import { layoutExplainTree } from './explain-layout.util';

@Component({
  selector: 'app-explain-tree',
  imports: [DecimalPipe, StatusBadgeComponent, MetricChipComponent, EmptyStateComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './explain-tree.component.html',
  styleUrl: './explain-tree.component.scss',
})
export class ExplainTreeComponent {
  readonly store = inject(WorkspaceStore);
  readonly viewTab = signal<'plan' | 'raw'>('plan');
  readonly zoom = signal<number>(1);

  readonly layout = computed(() => layoutExplainTree(this.store.currentExplain()?.planTree));

  onMetricChange(event: Event): void {
    this.store.setMetricMode((event.target as HTMLSelectElement).value as ExplainMetricMode);
  }

  adjustZoom(delta: number): void {
    const next = Math.min(1.4, Math.max(0.6, Number((this.zoom() + delta).toFixed(1))));
    this.zoom.set(next);
  }

  formatMetric(node: ExplainPlanNodeDto): string {
    switch (this.store.metricMode()) {
      case 'time':
        return `${node.exclusiveTimeMs.toFixed(2)} ms`;
      case 'cost':
        return `cost ${node.totalCost.toFixed(1)}`;
      case 'rows':
        return `${node.actualRows} rows`;
      case 'blocks':
      default:
        return `${node.exclusiveSharedBlocks} blks`;
    }
  }

  ioRatioPct(node: ExplainPlanNodeDto): number {
    const total = this.store.currentExplain()?.summary.totalSharedBlocks ?? 1;
    if (total <= 0) return 0;
    return Math.min(100, Math.round((node.exclusiveSharedBlocks / total) * 100));
  }

  badgeTone(badge: string): BadgeTone {
    if (badge === 'Seq Scan' || badge === 'Rows Removed' || badge === 'Filter Waste') return 'danger';
    if (badge === 'Index Only') return 'success';
    if (badge === 'Heap Fetches' || badge === 'Bad Estimate' || badge === 'Most I/O' || badge === 'Slowest') {
      return 'warning';
    }
    return 'neutral';
  }
}
