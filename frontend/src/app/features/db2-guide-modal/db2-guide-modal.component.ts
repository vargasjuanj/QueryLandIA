import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { WorkspaceStore } from '../../core/state/workspace.store';

interface OperatorEquivalence {
  concept: string;
  postgres: string;
  db2: string;
  sqlServer: string;
  tuningNote: string;
}

interface IndexingPatternMap {
  rule: string;
  challengeId: string;
  title: string;
  summary: string;
}

@Component({
  selector: 'app-db2-guide-modal',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './db2-guide-modal.component.html',
  styleUrl: './db2-guide-modal.component.scss',
})
export class Db2GuideModalComponent {
  readonly store = inject(WorkspaceStore);
  readonly activeTab = signal<'equivalences' | 'rules'>('equivalences');

  readonly equivalences: OperatorEquivalence[] = [
    {
      concept: 'Lectura completa de tabla',
      postgres: 'Seq Scan',
      db2: 'TBSCAN (Table Scan)',
      sqlServer: 'Table Scan / Clustered Index Scan',
      tuningNote: 'Señal de alerta en tablas grandes: falta índice utilizable o hubo predicado no-SARGable.',
    },
    {
      concept: 'Navegación B-Tree + salto Heap',
      postgres: 'Index Scan / Bitmap Scan',
      db2: 'IXSCAN + FETCH',
      sqlServer: 'Index Seek + Key/RID Lookup',
      tuningNote: 'Navega Root -> Leaf, pero salta a páginas de datos por columnas fuera del índice.',
    },
    {
      concept: 'B-Tree cubriente (0 Heap)',
      postgres: 'Index Only Scan',
      db2: 'IXSCAN (Index-Only Access)',
      sqlServer: 'Index Seek (Covering INCLUDE)',
      tuningNote: 'Todas las columnas viven en el índice (en DB2 for i van al final de la clave; en PG/SQL Server usar INCLUDE).',
    },
    {
      concept: 'Filtro que acota el árbol',
      postgres: 'Index Cond',
      db2: 'START / STOP Key Predicates',
      sqlServer: 'Seek Predicate',
      tuningNote: 'Limita el inicio y fin del rango en hojas B-Tree (O(log N) + rango acotado).',
    },
    {
      concept: 'Filtro extra fila por fila (Trampa)',
      postgres: 'Filter (Rows Removed)',
      db2: 'SARG Predicate (¡Ojo el nombre!)',
      sqlServer: 'Predicate (Residual)',
      tuningNote: 'En tuning SQL "SARGable" es bueno (acota el árbol), pero en EXPLAIN DB2 "SARG" significa filtro fila a fila SIN acotar START/STOP.',
    },
    {
      concept: 'Ordenamiento explícito',
      postgres: 'Sort (Memory / Disk)',
      db2: 'SORT',
      sqlServer: 'Sort',
      tuningNote: 'Se elimina alineando índice compuesto: igualdad (=) primero y columnas ORDER BY después.',
    },
    {
      concept: 'Paginación constante vs OFFSET',
      postgres: 'WHERE (ts, id) < (?, ?) LIMIT N',
      db2: 'FETCH FIRST N ROWS ONLY (Keyset)',
      sqlServer: 'Keyset vs OFFSET-FETCH',
      tuningNote: 'OFFSET 10000 descarta 10.000 filas cada vez; Keyset busca directo en O(1).',
    },
  ];

  readonly indexingPatterns: IndexingPatternMap[] = [
    {
      rule: 'PG-R01 · Predicados',
      challengeId: 'challenge-1',
      title: 'Funciones en WHERE rompen el B-Tree',
      summary: 'Dejá la columna limpia de un lado (sin EXTRACT, TO_CHAR, CAST ni UPPER). Usá intervalos >= AND <.',
    },
    {
      rule: 'PG-R03 · Prefijo B-Tree',
      challengeId: 'challenge-2',
      title: 'Prefijo izquierdo y Orden (Igualdad -> Rango/ORDER BY)',
      summary: 'En índice (A, B), filtrar solo B rompe el prefijo. Poné igualdades primero y columnas de ORDER BY al final.',
    },
    {
      rule: 'PG-R04 · Covering',
      challengeId: 'challenge-3',
      title: 'Covering Index (INCLUDE -> Index Only Scan)',
      summary: 'Evitá FETCH / Key Lookup a la tabla (Heap) agregando las columnas del SELECT en INCLUDE.',
    },
    {
      rule: 'PG-R02 · Parcial',
      challengeId: 'challenge-4',
      title: 'Selectividad extrema e Índices Parciales',
      summary: "Indexar solo el subconjunto caliente (WHERE status = 'PENDING') reduce ~99% el tamaño del índice.",
    },
    {
      rule: 'PG-R02 · JOINs',
      challengeId: 'challenge-5',
      title: 'Nested Loops vs Hash Join',
      summary: 'En Hash Join indexá los WHERE selectivos; en Nested Loops indexá además la FK de la tabla interna.',
    },
    {
      rule: 'PG-R05 · Anti-Join',
      challengeId: 'challenge-6',
      title: 'Anti-Join seguro: NOT EXISTS vs COUNT(*)=0 / NOT IN',
      summary: 'NOT EXISTS corta en el primer match y nunca devuelve 0 filas por culpa de un NULL como pasa con NOT IN.',
    },
    {
      rule: 'PG-R06 · Window',
      challengeId: 'challenge-7',
      title: 'Top-N por grupo con ROW_NUMBER() sin Sort pesado',
      summary: 'Un índice (PARTITION BY cols, ORDER BY cols) alimenta el WindowAgg de forma ordenada.',
    },
    {
      rule: 'PG-R05 · Keyset',
      challengeId: 'challenge-8',
      title: 'Paginación Keyset vs OFFSET profundo',
      summary: 'Reemplazá OFFSET N por cursor compuesto (created_at, id) < (...) apoyado en índice.',
    },
    {
      rule: 'PG-R01/R04 · Seguros Q1',
      challengeId: 'challenge-9',
      title: 'Join 3 tablas + Aritmética + Covering E-R-S',
      summary: 'Convertí fecha_emision / 10000 en rango >= AND <= e incluí cuota_id en INCLUDE para Index Only Scan.',
    },
    {
      rule: 'PG-R02/R05 · Seguros Q2',
      challengeId: 'challenge-10',
      title: 'Anti-Join NOT EXISTS + Top-N ordenado',
      summary: 'Ordená cuotas(pagada, fecha_vencimiento) con INCLUDE y siniestros(poliza_id) para cortar al instante en FETCH FIRST 10.',
    },
  ];

  jumpToChallenge(challengeId: string): void {
    void this.store.selectChallenge(challengeId);
    this.store.toggleDb2Guide(false);
  }
}
