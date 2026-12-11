# PG-R03 — Filter Masivo tras Índice (`Rows Removed by Filter`) y Selectividad

* **Regla asociada:** `PG-R03`
* **Señal empírica en `EXPLAIN (ANALYZE, BUFFERS)`:** Un nodo `Index Scan` o `Seq Scan` con `Rows Removed by Filter` elevado indica trabajo inútil de CPU e I/O leyendo páginas que no cumplen el filtro completo.
* **Causas comunes:**
  * Falta una columna selectiva en el índice (`customer_id` en `Filter` mientras el índice solo filtra `created_at`).
  * Datos muy sesgados (`status = 'PAID'` = 88% vs `status = 'PENDING'` = 1%): para valores poco selectivos (88%), PostgreSQL elegirá correctamente `Seq Scan`; para valores raros (1%), un **Índice Parcial (`CREATE INDEX ... WHERE status = 'PENDING'`)** es muchísimo más chico, rápido y barato de mantener.
