import { ChangeDetectionStrategy, Component, inject, OnInit } from '@angular/core';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { WorkspaceStore } from './core/state/workspace.store';
import { AiCoachDrawerComponent } from './features/ai-coach-drawer/ai-coach-drawer.component';
import { BTreeVisualizerComponent } from './features/btree-visualizer/btree-visualizer.component';
import { ConnectionModalComponent } from './features/connection-modal/connection-modal.component';
import { Db2GuideModalComponent } from './features/db2-guide-modal/db2-guide-modal.component';
import { ExplainTreeComponent } from './features/explain-tree/explain-tree.component';
import { IndexBuilderModalComponent } from './features/index-builder/index-builder-modal.component';
import { SqlEditorComponent } from './features/sql-editor/sql-editor.component';
import { TopBarComponent } from './layout/top-bar/top-bar.component';

@Component({
  selector: 'app-root',
  imports: [
    TopBarComponent,
    SqlEditorComponent,
    ExplainTreeComponent,
    BTreeVisualizerComponent,
    AiCoachDrawerComponent,
    IndexBuilderModalComponent,
    Db2GuideModalComponent,
    ConnectionModalComponent,
    MatProgressBarModule,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App implements OnInit {
  readonly store = inject(WorkspaceStore);

  ngOnInit(): void {
    void this.store.initialize();
  }
}
