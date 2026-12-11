# PG-R04 — Saltos al Heap (`Heap Fetches`) e Índices Cubrientes con `INCLUDE`

* **Regla asociada:** `PG-R04`
* **El costo del Heap Fetch:** Un `Index Scan` lee el índice y luego salta a páginas aleatorias del Heap (`Shared Hit/Read Blocks`) para traer columnas que no están en el índice (empeorado por `SELECT *`).
* **Solución en PostgreSQL (`INCLUDE` → `Index Only Scan`):**
  * Proyectar solo las columnas necesarias.
  * Incluir columnas de solo-proyección con `CREATE INDEX ... ON tabla (clave) INCLUDE (col1, col2)`.
  * Mantener el **Visibility Map** limpio con `VACUUM ANALYZE`: cuando las páginas son *all-visible*, PostgreSQL resuelve la consulta con `Index Only Scan` y **`Heap Fetches: 0`**.
