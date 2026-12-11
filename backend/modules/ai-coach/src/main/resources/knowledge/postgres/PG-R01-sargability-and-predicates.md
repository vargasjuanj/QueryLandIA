# PG-R01 — Sargabilidad, Funciones en WHERE y Límites Explícitos

* **Regla asociada:** `PG-R01`
* **Predicado de Acceso (`Index Cond`) vs. Predicado de Filtro (`Filter`):**
  * **`Index Cond`:** condiciones resueltas directamente navegando el B-Tree desde la raíz hasta la hoja.
  * **`Filter` + `Rows Removed by Filter`:** filas que el motor tuvo que leer (de hojas o del Heap) y evaluar una por una para descartarlas después.
* **Funciones sobre columnas (`EXTRACT`, `DATE_TRUNC`, `LOWER`, `TRIM`, aritmética):**
  * Escribir `WHERE EXTRACT(YEAR FROM created_at) = 2025` impide usar un índice estándar sobre `(created_at)` porque el B-Tree ordena `TIMESTAMP` crudos, no resultados de `EXTRACT()`.
  * **Solución SARGable:** reescribir como rango explícito `created_at >= '2025-01-01' AND created_at < '2026-01-01'` (o usar un índice funcional si la consulta no puede reescribirse).
* **Comodines en `LIKE`:** `'ABC%'` usa índice B-Tree en rango (con `varchar_pattern_ops` en locales no-C); `'%ABC'` rompe el prefijo izquierdo.
