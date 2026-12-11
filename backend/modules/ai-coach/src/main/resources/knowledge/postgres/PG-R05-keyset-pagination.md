# PG-R05 — Paginación Keyset (*Seek Method*) vs. `OFFSET`

* **Regla asociada:** `PG-R05`
* **Por qué falla `OFFSET`:** `ORDER BY created_at DESC, id DESC LIMIT 20 OFFSET 40000` obliga a PostgreSQL a leer y descartar las 40.000 filas previas en cada página (`O(N)` creciente en tiempo y `Shared Blocks`).
* **Solución Keyset Pagination:**
  * Usar el último cursor visto: `WHERE (created_at, id) < ($1, $2) ORDER BY created_at DESC, id DESC LIMIT 20` con índice `(created_at DESC, id DESC)`.
  * Tiempo y bloques leídos constantes (`O(log N)`) sin importar la profundidad de página.
