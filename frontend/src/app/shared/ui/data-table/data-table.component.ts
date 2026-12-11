import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { EmptyStateComponent } from '../empty-state/empty-state.component';

@Component({
  selector: 'app-data-table',
  imports: [EmptyStateComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './data-table.component.html',
  styleUrl: './data-table.component.scss',
})
export class DataTableComponent {
  readonly columns = input.required<string[]>();
  readonly rows = input.required<Record<string, unknown>[]>();
  readonly maxRows = input<number>(50);
  readonly truncated = input<boolean>(false);
  readonly emptyMessage = input<string>('La consulta devolvió 0 filas.');

  readonly visibleRows = computed(() => this.rows().slice(0, this.maxRows()));

  formatCell(value: unknown): string {
    if (value === null || value === undefined) return 'NULL';
    if (value instanceof Date) {
      return Number.isNaN(value.getTime()) ? String(value) : value.toISOString().replace('T', ' ').slice(0, 19);
    }
    return String(value);
  }
}
