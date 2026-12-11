import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DataTableComponent } from './data-table.component';

describe('DataTableComponent', () => {
  let fixture: ComponentFixture<DataTableComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DataTableComponent],
    }).compileComponents();
    fixture = TestBed.createComponent(DataTableComponent);
  });

  it('renders dynamic columns, respects maxRows and formats dates concisely', async () => {
    fixture.componentRef.setInput('columns', ['id', 'created_at']);
    fixture.componentRef.setInput('maxRows', 1);
    fixture.componentRef.setInput('truncated', true);
    fixture.componentRef.setInput('rows', [
      { id: 101, created_at: new Date('2025-08-06T08:42:28.000Z') },
      { id: 102, created_at: new Date('2025-08-07T08:42:28.000Z') },
    ]);
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('101');
    expect(text).toContain('2025-08-06 08:42:28');
    expect(text).not.toContain('102');
    expect(text).toContain('Mostrando primeras 1 de 2 filas');
  });

  it('renders custom emptyMessage when rows are empty', async () => {
    fixture.componentRef.setInput('columns', ['id']);
    fixture.componentRef.setInput('rows', []);
    fixture.componentRef.setInput('emptyMessage', 'Sin registros.');
    fixture.detectChanges();
    await fixture.whenStable();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Sin registros.');
  });
});
