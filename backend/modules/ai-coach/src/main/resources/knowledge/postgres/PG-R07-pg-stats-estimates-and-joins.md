# PG-R07 — Estadísticas `pg_stats`, Estimación de Filas y Estrategias de Join

* **Regla asociada:** `PG-R07`
* **Estimación errónea (`Plan Rows` vs `Actual Rows >= 10x`):** Cuando las estadísticas están viejas o falta `ANALYZE`, `pg_stats` (`histogram_bounds`, `most_common_vals`, `n_distinct`) induce al optimizador a elegir mal entre `Seq Scan` vs `Index Scan` o `Nested Loop` vs `Hash Join`.
* **Estrategias de Join en PostgreSQL:**
  * **Nested Loop Join:** óptimo para pocas filas externas + índice exacto en tabla interna; catastrófico si falta índice interno.
  * **Hash Join:** óptimo para joins grandes sin orden previo si entra en `work_mem`.
  * **Merge Join:** óptimo cuando ambas entradas llegan ordenadas (por índice o `Sort`).
* **Checklist:** ejecutar `ANALYZE tabla` tras cargas o nuevos índices y evitar `UNION` cuando corresponde `UNION ALL`.
