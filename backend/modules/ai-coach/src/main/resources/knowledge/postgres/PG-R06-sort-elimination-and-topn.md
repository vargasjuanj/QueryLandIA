# PG-R06 — Eliminación de `Sort`, *Disk Spill* (`External Merge`) y Top-N

* **Regla asociada:** `PG-R06`
* **Ordenamiento pipelined sin `Sort`:** Como las hojas del B-Tree ya están ordenadas y enlazadas bidireccionalmente, un índice alineado a `(filtro_igualdad, col_ordenamiento DESC)` entrega filas preordenadas, eliminando el nodo `Sort`.
* **Riesgo de `Disk Spill`:** Cuando un `Sort` supera `work_mem`, en el JSON de `EXPLAIN` aparece `Sort Space Type: Disk` (`External Merge`), multiplicando la latencia.
* **Top-N (`LIMIT N`):** Combinar índice ordenado con `LIMIT N` permite a PostgreSQL detener el escaneo apenas completa las `N` filas.
