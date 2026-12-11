import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { WorkspaceStore } from '../../core/state/workspace.store';

@Component({
  selector: 'app-connection-modal',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './connection-modal.component.html',
  styleUrl: './connection-modal.component.scss',
})
export class ConnectionModalComponent {
  readonly store = inject(WorkspaceStore);

  readonly host = signal<string>('localhost');
  readonly port = signal<number>(5432);
  readonly database = signal<string>('');
  readonly schema = signal<string>('public');
  readonly username = signal<string>('postgres');
  readonly password = signal<string>('');
  readonly ssl = signal<boolean>(false);

  onPortInput(event: Event): void {
    const num = Number((event.target as HTMLInputElement).value);
    this.port.set(Number.isFinite(num) && num > 0 ? num : 5432);
  }

  onSslChange(event: Event): void {
    this.ssl.set((event.target as HTMLInputElement).checked);
  }

  strVal(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  submit(): void {
    if (!this.database().trim() || !this.username().trim()) return;
    void this.store.connectExternalDb({
      host: this.host().trim() || 'localhost',
      port: this.port(),
      database: this.database().trim(),
      schema: this.schema().trim() || 'public',
      username: this.username().trim(),
      password: this.password(),
      ssl: this.ssl(),
    });
  }
}
