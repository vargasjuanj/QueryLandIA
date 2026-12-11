import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltipModule } from '@angular/material/tooltip';
import { FREE_SQL_MODE_ID, WorkspaceStore } from '../../core/state/workspace.store';
import { StatusBadgeComponent } from '../../shared/ui/status-badge/status-badge.component';

@Component({
  selector: 'app-top-bar',
  imports: [StatusBadgeComponent, MatButtonModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './top-bar.component.html',
  styleUrl: './top-bar.component.scss',
})
export class TopBarComponent {
  readonly store = inject(WorkspaceStore);

  enterChallengesMode(): void {
    if (this.store.isExternalDb()) {
      void this.store.disconnectExternalDb();
      return;
    }
    if (this.store.isFreeSqlMode()) {
      const target = this.store.challenges()[1]?.id ?? this.store.challenges()[0]?.id;
      if (target) {
        void this.store.selectChallenge(target);
      }
    }
  }

  enterFreeSqlMode(): void {
    void this.store.selectChallenge(FREE_SQL_MODE_ID);
  }

  onChallengeChange(event: Event): void {
    const id = (event.target as HTMLSelectElement).value;
    void this.store.selectChallenge(id);
  }

  toggleAi(): void {
    this.store.toggleAiDrawer();
  }
}
