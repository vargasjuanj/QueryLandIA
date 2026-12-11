import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  OnInit,
  signal,
  viewChild,
} from '@angular/core';
import type { EditorView } from '@codemirror/view';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltipModule } from '@angular/material/tooltip';
import { WorkspaceStore } from '../../core/state/workspace.store';
import { DataTableComponent } from '../../shared/ui/data-table/data-table.component';
import { EmptyStateComponent } from '../../shared/ui/empty-state/empty-state.component';
import { PanelHeaderComponent } from '../../shared/ui/panel-header/panel-header.component';
import { StatusBadgeComponent } from '../../shared/ui/status-badge/status-badge.component';

@Component({
  selector: 'app-sql-editor',
  imports: [
    PanelHeaderComponent,
    DataTableComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
    MatButtonModule,
    MatTooltipModule,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './sql-editor.component.html',
  styleUrl: './sql-editor.component.scss',
})
export class SqlEditorComponent implements OnInit {
  readonly store = inject(WorkspaceStore);
  private readonly destroyRef = inject(DestroyRef);
  private readonly cmHost = viewChild<ElementRef<HTMLDivElement>>('cmHost');

  readonly lowerTab = signal<'results' | 'schema'>('results');
  readonly fallbackTextarea = signal<boolean>(false);

  private editorView: EditorView | null = null;
  private updatingFromEditor = false;

  constructor() {
    effect(() => {
      const storeSql = this.store.sql();
      if (this.editorView && !this.updatingFromEditor) {
        const current = this.editorView.state.doc.toString();
        if (current !== storeSql) {
          this.editorView.dispatch({
            changes: { from: 0, to: current.length, insert: storeSql },
          });
        }
      }
    });
  }

  async ngOnInit(): Promise<void> {
    const host = this.cmHost()?.nativeElement;
    if (!host || typeof window === 'undefined' || navigator.userAgent.includes('jsdom')) {
      this.fallbackTextarea.set(true);
      return;
    }

    try {
      const [{ EditorView, keymap, lineNumbers }, { EditorState }, { sql, PostgreSQL }, { oneDark }] =
        await Promise.all([
          import('@codemirror/view'),
          import('@codemirror/state'),
          import('@codemirror/lang-sql'),
          import('@codemirror/theme-one-dark'),
        ]);

      const state = EditorState.create({
        doc: this.store.sql(),
        extensions: [
          lineNumbers(),
          sql({ dialect: PostgreSQL }),
          oneDark,
          keymap.of([
            {
              key: 'Ctrl-Enter',
              mac: 'Mod-Enter',
              run: () => {
                void this.store.runExplain();
                return true;
              },
            },
          ]),
          EditorView.updateListener.of((update) => {
            if (update.docChanged) {
              this.updatingFromEditor = true;
              this.store.updateSql(update.state.doc.toString());
              this.updatingFromEditor = false;
            }
          }),
        ],
      });

      this.editorView = new EditorView({ state, parent: host });
      this.destroyRef.onDestroy(() => this.editorView?.destroy());
    } catch {
      this.fallbackTextarea.set(true);
    }
  }

  onFallbackInput(event: Event): void {
    this.store.updateSql((event.target as HTMLTextAreaElement).value);
  }

  formatBytes(bytes?: number): string {
    if (!bytes || bytes <= 0) return '0 B';
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }
}
