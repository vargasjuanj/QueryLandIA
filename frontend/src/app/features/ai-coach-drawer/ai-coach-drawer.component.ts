import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { CreateIndexRequest } from '../../core/models/querylandia.models';
import { WorkspaceStore } from '../../core/state/workspace.store';
import { IndexSignaturePipe } from '../../shared/pipes/index-signature.pipe';
import { EmptyStateComponent } from '../../shared/ui/empty-state/empty-state.component';
import { StatusBadgeComponent } from '../../shared/ui/status-badge/status-badge.component';

@Component({
  selector: 'app-ai-coach-drawer',
  imports: [StatusBadgeComponent, EmptyStateComponent, IndexSignaturePipe, MatButtonModule, MatProgressBarModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ai-coach-drawer.component.html',
  styleUrl: './ai-coach-drawer.component.scss',
})
export class AiCoachDrawerComponent {
  readonly store = inject(WorkspaceStore);
  readonly question = signal<string>('');
  readonly copiedDdl = signal<boolean>(false);

  readonly starterQuestions = [
    '¿Por qué es lenta esta consulta?',
    '¿Qué índice me conviene crear?',
    '¿Por qué ignoró mi índice?',
  ];

  onQuestionInput(event: Event): void {
    this.question.set((event.target as HTMLInputElement).value);
  }

  askQuick(q: string): void {
    this.question.set(q);
    void this.store.askAiCoach(q);
  }

  applyAndMeasure(req: CreateIndexRequest): void {
    void this.store.applySuggestedIndexAndMeasure(req);
  }

  formatDdl(req: CreateIndexRequest): string {
    const schema = this.store.connectionStatus().schema || 'public';
    const cols = req.keyColumns
      .map((c) => (c.endsWith(':desc') ? `${c.slice(0, -5)} DESC` : c))
      .join(', ');
    let ddl = `CREATE INDEX idx_custom_${req.table} ON ${schema}.${req.table} (${cols})`;
    if (req.includeColumns && req.includeColumns.length > 0) {
      ddl += ` INCLUDE (${req.includeColumns.join(', ')})`;
    }
    if (req.partialColumn && req.partialValue) {
      ddl += ` WHERE ${req.partialColumn} = '${req.partialValue}'`;
    }
    return `${ddl};`;
  }

  copyDdl(req: CreateIndexRequest): void {
    const ddl = this.formatDdl(req);
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      void navigator.clipboard.writeText(ddl);
      this.copiedDdl.set(true);
      setTimeout(() => this.copiedDdl.set(false), 2000);
    }
  }
}
