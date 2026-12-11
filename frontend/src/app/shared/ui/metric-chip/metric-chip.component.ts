import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'app-metric-chip',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './metric-chip.component.html',
  styleUrl: './metric-chip.component.scss',
})
export class MetricChipComponent {
  readonly label = input.required<string>();
  readonly value = input.required<string | number>();
}
